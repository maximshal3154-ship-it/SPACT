package dev.factions.war.sim;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.JobType;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.work.GatherSession;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;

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

    private final UUID entityId;
    private int tickCount;
    private long foodNeed;
    private final List<ItemStack> carried = new ArrayList<>();
    @Nullable
    private GatherSession session;
    @Nullable
    private JobType sessionJob;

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
    public GatherSession session() {
        return session;
    }

    public String sessionJobDebug() {
        return sessionJob == null ? "unassigned" : sessionJob.id();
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
        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());

        foodNeed += interval;
        handleThreats(mob, level);
        handleHunger(server, level, mob, worldData);
        handleJob(server, level, mob, profile, worldData);
    }

    // --- threats ------------------------------------------------------------

    private void handleThreats(Mob mob, ServerLevel level) {
        String ownFaction = dev.factions.war.member.MembershipAttachments.get(mob).factionId();
        List<Monster> threats = level.getEntitiesOfClass(Monster.class,
                mob.getBoundingBox().inflate(8.0),
                m -> m != mob && m.isAlive()
                        && !ownFaction.equals(dev.factions.war.member.MembershipAttachments.get(m).factionId()));
        if (threats.isEmpty()) {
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

    private void handleHunger(MinecraftServer server, ServerLevel level, Mob mob,
                              FactionWorldData worldData) {
        if (foodNeed < 6000) {
            return;
        }
        ItemStack food = GatherSession.takeCarried(carried,
                s -> s.has(DataComponents.FOOD), 1);
        if (food != null) {
            eatOne();
            return;
        }
        net.minecraft.core.BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(), storage.getZ() + 0.5, 1.1);
            return;
        }
        int price = FactionsWarConfig.WAGES_ENABLED.get()
                ? FactionsWarConfig.FOOD_PRICE_SCARCITY_STEP.get() : 0;
        buyFood(server, level, mob, worldData, price);
    }

    /**
     * Market purchase (spec 9): the buyer picks the cheapest food in stock and
     * pays its current price (base + scarcity surcharge) in real currency items
     * into the market storage. Without money the NPC simply stays hungry. If
     * the market chest is a member's business, the coins stay there as the
     * owner's earnings; otherwise they become producer revenue, paid to food
     * producers on payday (farmers sell what they make).
     */
    private void buyFood(MinecraftServer server, ServerLevel level, Mob mob,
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
        if (chosen == null || countCarried(payItem) < price) {
            return;
        }
        final String boughtId = chosen;
        ItemStack bought = StorageManager.withdraw(server, worldData, level.dimension(),
                mob.blockPosition(), s -> itemIdOf(s).equals(boughtId), 1);
        if (bought == null) {
            return;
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
    }

    private int countCarried(String itemId) {
        int n = 0;
        for (ItemStack s : carried) {
            if (itemIdOf(s).equals(itemId)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private java.util.List<ItemStack> takeCarriedByItem(String itemId, int count) {
        java.util.List<ItemStack> out = new ArrayList<>();
        int need = count;
        java.util.Iterator<ItemStack> it = carried.iterator();
        while (it.hasNext() && need > 0) {
            ItemStack s = it.next();
            if (itemIdOf(s).equals(itemId)) {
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
                default -> null;
            };
            sessionJob = job;
        }
        if (session != null) {
            session.tick(server, level, mob, profile, carried, worldData);
        }
    }

    /** Called when the entity is gone: re-drop anything still carried. */
    public void release(@Nullable ServerLevel level, @Nullable Mob mob) {
        if (level != null && mob != null && mob.isAlive()) {
            GatherSession.dropCarried(level, mob, carried);
        }
        carried.clear();
        session = null;
    }
}
