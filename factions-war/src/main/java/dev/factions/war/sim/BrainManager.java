package dev.factions.war.sim;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.job.JobBoard;
import dev.factions.war.member.MembershipAttachments;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives NpcBrain instances with a tick budget (spec 34): each brain runs its
 * decision pass every aiTickInterval ticks (staggered by hash), and the job
 * board reruns on a slower cadence. Brains are only for living mobs carrying
 * faction membership; carried drops are re-spawned when an entity goes away.
 */
public final class BrainManager {

    private static final Map<UUID, Entry> BRAINS = new ConcurrentHashMap<>();
    private static long jobBoardCooldown = 0;
    private static long populationCooldown = 0;
    private static long wageCooldown = 1;
    private static long kitchenCooldown = 1;
    private static long settlementCooldown = 1;
    private static long constructionCooldown = 1;
    private static long autoBuildCooldown = 1;
    private static long infraCooldown = 1;
    private static long structureCooldown = 1;
    private static long caravanCooldown = 1;
    private static long councilCooldown = 1;
    private static long militiaCooldown = 1;
    private static long battleCooldown = 1;
    private static long socialCooldown = 1;
    private static long remoteCooldown = 1;

    private static final class Entry {
        final NpcBrain brain;
        final WeakReference<LivingEntity> entity;

        Entry(NpcBrain brain, LivingEntity entity) {
            this.brain = brain;
            this.entity = new WeakReference<>(entity);
        }
    }

    private BrainManager() {
    }

    public static void ensureRegistered(LivingEntity entity) {
        if (entity.level().isClientSide() || !(entity instanceof Mob)) {
            return;
        }
        if (!MembershipAttachments.get(entity).present()) {
            return;
        }
        BRAINS.computeIfAbsent(entity.getUUID(), id -> new Entry(new NpcBrain(id), entity));
    }

    public static void unregister(UUID entityId) {
        BRAINS.remove(entityId);
    }

    @Nullable
    public static NpcBrain brainOf(UUID entityId) {
        Entry e = BRAINS.get(entityId);
        return e == null ? null : e.brain;
    }

    public static int brainCount() {
        return BRAINS.size();
    }

    /** Snapshot of all live brains (for chunk loading and admin passes). */
    public static java.util.List<NpcBrain> brains() {
        java.util.List<NpcBrain> out = new java.util.ArrayList<>(BRAINS.size());
        for (Entry e : BRAINS.values()) {
            out.add(e.brain);
        }
        return out;
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living) {
            ensureRegistered(living);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Iterator<Map.Entry<UUID, Entry>> it = BRAINS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entry> e = it.next();
            LivingEntity entity = e.getValue().entity.get();
            boolean dead = entity == null || entity.isRemoved() || !entity.isAlive();
            if (dead) {
                ServerLevel level = entity != null && entity.level() instanceof ServerLevel sl ? sl : null;
                e.getValue().brain.release(level, entity instanceof Mob mob ? mob : null);
                it.remove();
                continue;
            }
            NpcBrain brain = e.getValue().brain;
            brain.tick(server, (Mob) entity);
        }

        if (--jobBoardCooldown <= 0) {
            jobBoardCooldown = 200;
            JobBoard.tick(server);
        }

        if (--populationCooldown <= 0) {
            populationCooldown = Math.max(20, FactionsWarConfig.POPULATION_GROWTH_INTERVAL.get());
            dev.factions.war.population.PopulationManager.tick(server);
            dev.factions.war.family.FamilyManager.tick(server);
        }

        if (--wageCooldown <= 0) {
            boolean paid = dev.factions.war.economy.WageManager.tick(server);
            wageCooldown = FactionsWarConfig.WAGE_EVENING_TICKS.get() >= 0
                    ? (paid ? 200 : 100)
                    : Math.max(20, FactionsWarConfig.WAGE_INTERVAL.get());
        }

        if (--kitchenCooldown <= 0) {
            kitchenCooldown = 100;
            dev.factions.war.family.KitchenManager.tick(server);
        }

        if (--settlementCooldown <= 0) {
            settlementCooldown = 200;
            dev.factions.war.sim.SettlementChunkManager.tick(server);
        }

        if (--constructionCooldown <= 0) {
            constructionCooldown = 200;
            dev.factions.war.build.ConstructionManager.tick(server);
        }

        if (--autoBuildCooldown <= 0) {
            autoBuildCooldown = Math.max(100, FactionsWarConfig.AUTO_BUILD_INTERVAL.get());
            if (FactionsWarConfig.BRAIN_ENABLED.get()) {
                dev.factions.war.ai.FactionBrainManager.tick(server);
            } else {
                dev.factions.war.build.AutoBuildPlanner.tick(server);
            }
        }

        if (--infraCooldown <= 0) {
            infraCooldown = 200;
            dev.factions.war.infra.RoadManager.tick(server);
        }

        if (--structureCooldown <= 0) {
            structureCooldown = Math.max(20, FactionsWarConfig.STRUCTURE_SCAN_INTERVAL.get());
            dev.factions.war.infra.StructureScanner.tick(server);
        }

        if (--caravanCooldown <= 0) {
            caravanCooldown = Math.max(100, FactionsWarConfig.CARAVAN_INTERVAL.get());
            dev.factions.war.trade.CaravanManager.tick(server);
        }

        if (--councilCooldown <= 0) {
            councilCooldown = dev.factions.war.diplomacy.DiplomacyCouncil.nextInterval();
            dev.factions.war.diplomacy.DiplomacyCouncil.tick(server);
        }

        if (--militiaCooldown <= 0) {
            militiaCooldown = Math.max(100, FactionsWarConfig.MILITIA_INTERVAL.get());
            dev.factions.war.military.MobilizationManager.tick(server);
        }

        if (--battleCooldown <= 0) {
            battleCooldown = dev.factions.war.military.BattleManager.nextInterval();
            dev.factions.war.military.BattleManager.tick(server);
        }

        if (--socialCooldown <= 0) {
            socialCooldown = Math.max(100, FactionsWarConfig.SOCIAL_INTERVAL.get());
            dev.factions.war.social.SocialManager.tick(server);
        }

        if (--remoteCooldown <= 0) {
            remoteCooldown = Math.max(100, FactionsWarConfig.REMOTE_SIM_INTERVAL.get());
            dev.factions.war.remote.RemoteSimManager.tick(server);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Entry e : BRAINS.values()) {
            LivingEntity entity = e.entity.get();
            if (entity != null && entity.isAlive() && entity.level() instanceof ServerLevel level) {
                e.brain.release(level, entity instanceof Mob mob ? mob : null);
            }
        }
        BRAINS.clear();
    }
}
