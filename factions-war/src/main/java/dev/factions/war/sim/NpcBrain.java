package dev.factions.war.sim;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.JobType;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.work.GatherSession;
import dev.factions.war.work.WorkSession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-NPC decision core (spec 5, 15, 31.1). Utility-style checks on a throttled
 * schedule: threats first (traits decide fight/flight), then needs (simulated
 * hunger eats real food items), then the assigned job's work session.
 * Carried items are real drops picked up in the world; they are re-dropped if
 * the NPC is removed, so nothing is duplicated or destroyed.
 */
public class NpcBrain {

    private static final Logger LOG = LogUtils.getLogger();

    private final UUID entityId;
    private int tickCount;
    private long foodNeed;
    private final List<ItemStack> carried = new ArrayList<>();
    @Nullable
    private dev.factions.war.work.WorkSession session;
    @Nullable
    private JobType sessionJob;
    private boolean strollRemoved;

    @Nullable
    private BlockPos hungerNav;
    private int hungerCooldown;

    /** Brain ticks to wait before retrying the market after a failed purchase. */
    private static final int HUNGER_RETRY = 100;

    public NpcBrain(UUID entityId) {
        this.entityId = entityId;
    }

    public UUID entityId() {
        return entityId;
    }

    public List<ItemStack> carried() {
        return carried;
    }

    @Nullable
    public dev.factions.war.work.WorkSession session() {
        return session;
    }

    public String sessionJobDebug() {
        return sessionJob == null ? "unassigned" : sessionJob.id();
    }

    /** True while a work session is actively driving this NPC's day. */
    public boolean isWorking() {
        if (session == null) {
            return false;
        }
        String phase = session.phaseDebug();
        return !"IDLE".equals(phase) && !"DONE".equals(phase) && !"SCAN".equals(phase);
    }

    public long foodNeed() {
        return foodNeed;
    }

    public void tick(MinecraftServer server, Mob mob) {
        tickCount++;
        int interval = FactionsWarConfig.AI_TICK_INTERVAL.get();
        if (tickCount % interval != 0) {
            return;
        }
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        dev.factions.war.member.FactionMembership membership =
                dev.factions.war.member.MembershipAttachments.get(mob);
        if (!membership.present()) {
            return;
        }
        Faction faction = data.getFaction(membership.factionId());
        if (faction == null) {
            return;
        }
        MemberProfile profile = data.getProfile(mob.getUUID());
        if (profile == null) {
            profile = data.getOrCreateProfile(mob.getUUID(), faction.id().value(),
                    server.overworld().getGameTime());
        }
        NpcNames.ensure(profile, mob.getUUID());
        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());

        if (mob.onGround()
                && mob.getDeltaMovement().horizontalDistanceSqr() > 0.002
                && FactionsWarConfig.ROADS_ENABLED.get()) {
            worldData.infra().recordUse(level.dimension(), mob.blockPosition(), 64);
        }

        foodNeed += interval;
        handleThreats(mob, level);
        if (!handleHunger(server, level, mob, worldData)) {
            handleJob(server, level, mob, profile, worldData);
        }
    }

    // --- threats ------------------------------------------------------------

    private void handleThreats(Mob mob, ServerLevel level) {
        String ownFaction = dev.factions.war.member.MembershipAttachments.get(mob).factionId();
        List<Monster> threats = level.getEntitiesOfClass(Monster.class,
                mob.getBoundingBox().inflate(8.0),
                m -> m != mob && m.isAlive()
                        && !ownFaction.equals(dev.factions.war.member.MembershipAttachments.get(m).factionId()));
        if (threats.isEmpty()) {
            if (mob.getTarget() != null) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            return;
        }
        Monster nearest = threats.get(0);
        double nearestDist = nearest.distanceToSqr(mob);
        for (Monster m : threats) {
            double d = m.distanceToSqr(mob);
            if (d < nearestDist) {
                nearestDist = d;
                nearest = m;
            }
        }
        MemberProfile profile = FactionSaveData.get(level.getServer()).getProfile(mob.getUUID());
        int bravery = 50;
        if (profile != null && profile.traits().containsKey(MemberProfile.TRAIT_BRAVE)) {
            bravery = profile.traits().get(MemberProfile.TRAIT_BRAVE);
        }
        if (bravery >= 50 && mob.canAttack(nearest)) {
            mob.setTarget(nearest);
        } else {
            net.minecraft.world.phys.Vec3 away = mob.position()
                    .subtract(nearest.position()).normalize().scale(12.0)
                    .add(mob.position());
            mob.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
            mob.setTarget(null);
        }
    }

    // --- hunger -------------------------------------------------------------

    /**
     * Returns true when the brain is busy eating or walking to buy food: the
     * job session is paused so the two systems never fight over navigation.
     */
    private boolean handleHunger(MinecraftServer server, ServerLevel level, Mob mob,
                                 FactionWorldData worldData) {
        if (foodNeed < 6000) {
            return false;
        }
        String protectedCargo = session instanceof dev.factions.war.trade.CaravanSession cs
                ? cs.cargoItem() : null;
        ItemStack food = GatherSession.takeCarried(carried,
                s -> s.has(DataComponents.FOOD)
                        && (protectedCargo == null || !NpcBrain.itemIdOf(s).equals(protectedCargo)),
                1);
        if (food != null) {
            eatOne();
            return true;
        }
        if (hungerCooldown > 0) {
            hungerCooldown--;
            return false;
        }
        // Meal schedule (spec 5.4): buying at the market happens at fixed meal
        // times (2-3 per day); a starving NPC eats off-schedule too.
        if (!isMealTime(level) && foodNeed < 18000) {
            return false;
        }
        net.minecraft.core.BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            return false;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            if (mob.getNavigation().isDone() || !storage.equals(hungerNav)) {
                hungerNav = storage;
                if (!mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(),
                        storage.getZ() + 0.5, 1.1)) {
                    hungerNav = null;
                    hungerCooldown = HUNGER_RETRY;
                    return false;
                }
            }
            return true;
        }
        hungerNav = null;
        int price = FactionsWarConfig.WAGES_ENABLED.get()
                ? FactionsWarConfig.FOOD_PRICE_SCARCITY_STEP.get() : 0;
        if (!buyFood(server, level, mob, worldData, price)) {
            hungerCooldown = HUNGER_RETRY;
            return false;
        }
        return true;
    }

    /** True when the world time is inside one of the configured meal windows. */
    static boolean isMealTime(ServerLevel level) {
        long tod = Math.floorMod(level.getDayTime(), 24000L);
        for (long meal : mealTimes()) {
            long diff = Math.abs(tod - meal);
            if (diff <= 1000 || diff >= 23000) {
                return true;
            }
        }
        return false;
    }

    private static long[] mealTimes() {
        String raw = FactionsWarConfig.MEAL_TIMES.get();
        try {
            return java.util.Arrays.stream(raw.split(","))
                    .map(String::trim).filter(t -> !t.isEmpty())
                    .mapToLong(Long::parseLong).toArray();
        } catch (NumberFormatException ex) {
            return new long[]{6000, 13000, 19000};
        }
    }

    /**
     * Market purchase (spec 9): the buyer picks the cheapest food in stock and
     * pays its current price (base + scarcity surcharge) in real currency items
     * into the market storage. Without money the NPC simply stays hungry. If
     * the market chest is a member's business, the coins stay there as the
     * owner's earnings; otherwise they become producer revenue, paid to food
     * producers on payday (farmers sell what they make).
     */
    private boolean buyFood(MinecraftServer server, ServerLevel level, Mob mob,
                            FactionWorldData worldData, int scarcityStep) {
        String payItem = FactionsWarConfig.FOOD_PRICE_ITEM.get();
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        String chosen = null;
        int price = Integer.MAX_VALUE;
        for (String id : dev.factions.war.job.VacancyModel.FOOD_ITEMS) {
            int stock = counts.getOrDefault(id, 0);
            if (stock <= 0) {
                continue;
            }
            int p = dev.factions.war.economy.PriceModel.price(id, stock,
                    FactionsWarConfig.FOOD_PRICE_TARGET_STOCK.get(), scarcityStep);
            if (p < price) {
                price = p;
                chosen = id;
            }
        }
        if (chosen == null) {
            return false;
        }
        if (countCarried(payItem) < price) {
            dev.factions.war.economy.ExchangeManager.exchangeForIron(server, level, mob,
                    this, worldData, price - countCarried(payItem));
            if (countCarried(payItem) < price) {
                return false;
            }
        }
        final String boughtId = chosen;
        ItemStack bought = StorageManager.withdraw(server, worldData, level.dimension(),
                mob.blockPosition(), s -> itemIdOf(s).equals(boughtId), 1);
        if (bought == null) {
            return false;
        }
        java.util.List<ItemStack> coins = takeCarriedByItem(payItem, price);
        java.util.List<ItemStack> leftover = StorageManager.deposit(
                server, worldData, level.dimension(), mob.blockPosition(), coins);
        if (!leftover.isEmpty()) {
            GatherSession.dropCarried(level, mob, leftover);
        }
        net.minecraft.core.BlockPos storage =
                worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null || worldData.businessOwnerAt(level.dimension(), storage) == null) {
            worldData.addPendingProducerPay(price);
        }
        eatOne();
        return true;
    }

    public int countCarried(String itemId) {
        int n = 0;
        for (ItemStack s : carried) {
            if (itemIdOf(s).equals(itemId)) {
                n += s.getCount();
            }
        }
        return n;
    }

    public java.util.List<ItemStack> takeCarriedByItem(String itemId, int count) {
        return takeCarriedByFilter(s -> itemIdOf(s).equals(itemId), count);
    }

    public java.util.List<ItemStack> takeCarriedByFilter(java.util.function.Predicate<ItemStack> filter,
                                                         int count) {
        java.util.List<ItemStack> out = new ArrayList<>();
        int need = count;
        java.util.Iterator<ItemStack> it = carried.iterator();
        while (it.hasNext() && need > 0) {
            ItemStack s = it.next();
            if (filter.test(s)) {
                int take = Math.min(need, s.getCount());
                out.add(s.split(take));
                need -= take;
                if (s.isEmpty()) {
                    it.remove();
                }
            }
        }
        return out;
    }

    public static String itemIdOf(ItemStack s) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(s.getItem()).toString();
    }

    private void eatOne() {
        foodNeed = 0;
    }

    // --- work ---------------------------------------------------------------

    private void handleJob(MinecraftServer server, ServerLevel level, Mob mob,
                           MemberProfile profile, FactionWorldData worldData) {
        JobType job = JobType.parse(profile.profession());
        if (job == JobType.UNASSIGNED) {
            if (session != null) {
                session = null;
                sessionJob = null;
                GatherSession.dropGoods(level, mob, carried);
            }
            return;
        }
        if (session == null || sessionJob != job) {
            session = switch (job) {
                case MINER -> GatherSession.miner();
                case LUMBERJACK -> GatherSession.lumberjack();
                case FARMER -> GatherSession.farmer();
                case SMITH -> new dev.factions.war.work.SmeltSession();
                case BUILDER -> newSessionForBuilder(worldData, level, mob);
                case CARRIER -> new dev.factions.war.trade.CaravanSession();
                case ARCHER, SOLDIER -> new dev.factions.war.military.GarrisonSession();
                case SCOUT -> new dev.factions.war.work.ScoutSession();
                case HUNTER -> new dev.factions.war.work.HuntSession();
                case FISHER -> new dev.factions.war.work.FisherSession();
                default -> null;
            };
            sessionJob = job;
        }
        if (session != null) {
            session.tick(server, level, mob, profile, carried, worldData);
            if (job == JobType.BUILDER && "IDLE".equals(session.phaseDebug())) {
                WorkSession other = alternateBuilderSession(worldData, level, mob, session);
                if (other != null) {
                    GatherSession.deliverCarried(server, level, mob, carried, worldData);
                    session = other;
                }
            }
            if (!strollRemoved) {
                strollRemoved = true;
                mob.goalSelector.removeAllGoals(
                        g -> g instanceof RandomStrollGoal);
                if (FactionsWarConfig.DEBUG_LOGGING.get()) {
                    LOG.info("[brain {}] stroll goals cleared", mob.getUUID());
                }
            }
        }
        boolean idleEnough = session == null
                || session.phaseDebug().equals("SCAN") || session.phaseDebug().equals("IDLE");
        if (job != JobType.BUILDER) {
            dev.factions.war.work.CraftManager.tick(server, level, mob, this, worldData, idleEnough);
        }
    }

    /**
     * Builders alternate between raising blueprints and road work (spec 13.3):
     * whichever system has pending work takes the idle builder.
     */
    private dev.factions.war.work.WorkSession newSessionForBuilder(
            FactionWorldData worldData, ServerLevel level, Mob mob) {
        boolean sitesOpen = worldData.activeSites().stream()
                .anyMatch(s -> s.dimension().equals(level.dimension()));
        if (!sitesOpen && dev.factions.war.infra.RoadManager.hasWork(worldData,
                level.dimension())) {
            return new dev.factions.war.infra.RoadSession(profileFactionId(mob));
        }
        return new dev.factions.war.work.BuildSession();
    }

    @Nullable
    private dev.factions.war.work.WorkSession alternateBuilderSession(
            FactionWorldData worldData, ServerLevel level, Mob mob,
            dev.factions.war.work.WorkSession current) {
        boolean sitesOpen = worldData.activeSites().stream()
                .anyMatch(s -> s.dimension().equals(level.dimension()));
        boolean roadWork = dev.factions.war.infra.RoadManager.hasWork(worldData,
                level.dimension());
        if (current instanceof dev.factions.war.work.BuildSession && !sitesOpen && roadWork) {
            return new dev.factions.war.infra.RoadSession(profileFactionId(mob));
        }
        if (current instanceof dev.factions.war.infra.RoadSession && sitesOpen) {
            return new dev.factions.war.work.BuildSession();
        }
        return null;
    }

    private String profileFactionId(Mob mob) {
        return dev.factions.war.member.MembershipAttachments.get(mob).factionId();
    }

    /** Called when the entity is gone: re-drop anything still carried. */
    public void release(@Nullable ServerLevel level, @Nullable Mob mob) {
        if (level != null && mob != null && mob.isAlive()) {
            GatherSession.dropCarried(level, mob, carried);
            if (strollRemoved && mob instanceof PathfinderMob pathfinder) {
                strollRemoved = false;
                pathfinder.goalSelector.addGoal(6, new RandomStrollGoal(pathfinder, 1.0));
                if (FactionsWarConfig.DEBUG_LOGGING.get()) {
                    LOG.info("[brain {}] stroll goal restored", mob.getUUID());
                }
            }
        }
        carried.clear();
        session = null;
    }
}
