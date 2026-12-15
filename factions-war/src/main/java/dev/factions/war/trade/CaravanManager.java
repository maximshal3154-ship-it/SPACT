package dev.factions.war.trade;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Caravan dispatch and upkeep (spec 10, 9): periodically compares real storage
 * stock of faction pairs at peace or better, and when one has a surplus the
 * other lacks and can pay for, sends one idle member to physically carry the
 * goods. Lost caravans (dead carrier) are closed with a chronicle entry; the
 * cargo itself already dropped in the world with the carrier.
 */
public final class CaravanManager {

    private static final AtomicLong ID = new AtomicLong(1);

    private CaravanManager() {
    }

    public static void tick(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        long now = server.overworld().getGameTime();
        closeBrokenCaravans(server, data, now);

        int active = activeCount(data);
        int cap = FactionsWarConfig.MAX_ACTIVE_CARAVANS.get();
        if (!FactionsWarConfig.CARAVANS_ENABLED.get() || active >= cap) {
            return;
        }
        List<Faction> factions = new ArrayList<>(data.factions().values());
        factions.sort(java.util.Comparator.comparing(f -> f.id().value()));
        for (Faction from : factions) {
            if (active >= cap) {
                break;
            }
            if (!from.governanceMode().councilAllowed()) {
                continue;
            }
            if (dispatchOne(server, data, from, now)) {
                active++;
            }
        }
    }

    private static void closeBrokenCaravans(MinecraftServer server, FactionSaveData data,
                                            long now) {
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getWorldData(faction.id().value());
            if (worldData == null) {
                continue;
            }
            Iterator<Caravan> it = worldData.caravans().iterator();
            while (it.hasNext()) {
                Caravan c = it.next();
                if (!c.active()) {
                    it.remove();
                    continue;
                }
                if (findCarrier(server, c.carrier()) == null) {
                    it.remove();
                    data.addChronicleEvent(new ChronicleEvent(
                            now,
                            ChronicleEvent.TYPE_CARAVAN,
                            "faction.caravan_lost",
                            List.of(c.fromFaction(), c.toFaction()),
                            c.item() + " x" + (c.count() - c.delivered())));
                }
            }
        }
    }

    private static boolean dispatchOne(MinecraftServer server, FactionSaveData data,
                                       Faction from, long now) {
        String fromId = from.id().value();
        FactionWorldData worldData = data.getOrCreateWorldData(fromId);
        boolean busy = worldData.caravans().stream().anyMatch(Caravan::active);
        if (busy) {
            return false;
        }
        ResourceKey<net.minecraft.world.level.Level> dim = server.overworld().dimension();
        BlockPos origin = pickLoadedStorage(server, worldData, dim);
        if (origin == null) {
            return false;
        }
        Map<String, Integer> fromCounts = StorageManager.countItems(server, worldData);
        if (fromCounts.isEmpty()) {
            return false;
        }
        CaravanPlanner.Plan plan = null;
        String chosenTarget = null;
        BlockPos chosenDest = null;
        FactionWorldData chosenWorld = null;
        for (Faction to : data.factions().values()) {
            String toId = to.id().value();
            if (toId.equals(fromId)) {
                continue;
            }
            int relation = data.diplomacy().relation(fromId, toId);
            DiplomacyState state = DiplomacyState.of(relation);
            if (state.isAtWar() || state == DiplomacyState.HOSTILE) {
                continue;
            }
            FactionWorldData destWorld = data.getWorldData(toId);
            if (destWorld == null) {
                continue;
            }
            BlockPos dest = pickLoadedStorageNear(server, destWorld, dim, origin,
                    FactionsWarConfig.CARAVAN_MAX_DISTANCE.get());
            if (dest == null) {
                continue;
            }
            Map<String, Integer> toCounts = StorageManager.countItems(server, destWorld);
            if (toCounts.isEmpty()) {
                continue;
            }
            int destIron = CaravanPlanner.ironMinorValue(toCounts);
            CaravanPlanner.Plan candidate = CaravanPlanner.plan(fromCounts, toCounts,
                    relation, destIron,
                    FactionsWarConfig.CARAVAN_CAPACITY.get(),
                    FactionsWarConfig.CARAVAN_TARGET_STOCK.get(),
                    FactionsWarConfig.FOOD_PRICE_SCARCITY_STEP.get());
            if (candidate != null && (plan == null
                    || candidate.totalValue() > plan.totalValue())) {
                plan = candidate;
                chosenTarget = toId;
                chosenDest = dest;
                chosenWorld = destWorld;
            }
        }
        if (plan == null || chosenTarget == null || chosenDest == null) {
            return false;
        }
        Mob carrier = pickCarrier(server, data, fromId, worldData, origin);
        if (carrier == null) {
            return false;
        }
        MemberProfile profile = data.getProfile(carrier.getUUID());
        if (profile == null) {
            return false;
        }
        Caravan caravan = new Caravan(ID.getAndIncrement(), fromId, chosenTarget, dim,
                origin, chosenDest, plan.item(), plan.count(), plan.pricePerUnit(),
                carrier.getUUID(), now, profile.profession());
        profile.setProfession("carrier");
        data.putProfile(carrier.getUUID(), profile);
        worldData.addCaravan(caravan);
        data.addChronicleEvent(new ChronicleEvent(
                now,
                ChronicleEvent.TYPE_CARAVAN,
                "faction.caravan_dispatched",
                List.of(fromId, chosenTarget),
                plan.item() + " x" + plan.count() + ", price " + plan.pricePerUnit()));
        return true;
    }

    @Nullable
    private static BlockPos pickLoadedStorage(MinecraftServer server,
                                              FactionWorldData worldData,
                                              ResourceKey<net.minecraft.world.level.Level> dim) {
        ServerLevel level = server.getLevel(dim);
        if (level == null) {
            return null;
        }
        List<BlockPos> storages = new ArrayList<>(worldData.storagesIn(dim));
        storages.sort(java.util.Comparator.comparingLong(BlockPos::asLong));
        for (BlockPos pos : storages) {
            if (level.isLoaded(pos)
                    && level.getBlockEntity(pos) instanceof net.minecraft.world.Container) {
                return pos;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos pickLoadedStorageNear(MinecraftServer server,
                                                  FactionWorldData worldData,
                                                  ResourceKey<net.minecraft.world.level.Level> dim,
                                                  BlockPos near, int maxDistance) {
        ServerLevel level = server.getLevel(dim);
        if (level == null) {
            return null;
        }
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : worldData.storagesIn(dim)) {
            double d = pos.distSqr(near);
            if (d < bestDist && d <= (double) maxDistance * maxDistance
                    && level.isLoaded(pos)
                    && level.getBlockEntity(pos) instanceof net.minecraft.world.Container) {
                bestDist = d;
                best = pos;
            }
        }
        return best;
    }

    @Nullable
    private static Mob pickCarrier(MinecraftServer server, FactionSaveData data,
                                   String factionId, FactionWorldData worldData,
                                   BlockPos origin) {
        for (Map.Entry<java.util.UUID, MemberProfile> entry : data.profiles().entrySet()) {
            java.util.UUID memberId = entry.getKey();
            MemberProfile profile = entry.getValue();
            if (!factionId.equals(profile.factionId())) {
                continue;
            }
            if (worldData.isChild(memberId) || worldData.caravanOfCarrier(memberId) != null) {
                continue;
            }
            Mob mob = findCarrier(server, memberId);
            if (mob == null) {
                continue;
            }
            dev.factions.war.sim.NpcBrain brain =
                    dev.factions.war.sim.BrainManager.brainOf(memberId);
            boolean busy = brain != null && brain.isWorking();
            if (!JobBoardHelper.isFree(profile) && busy) {
                continue;
            }
            if (!mob.level().dimension().equals(server.overworld().dimension())) {
                continue;
            }
            if (mob.blockPosition().distSqr(origin) > 64.0 * 64.0) {
                continue;
            }
            return mob;
        }
        return null;
    }

    @Nullable
    private static Mob findCarrier(MinecraftServer server, java.util.UUID uuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(uuid);
            if (entity instanceof Mob mob && mob.isAlive() && !mob.isRemoved()) {
                return mob;
            }
        }
        return null;
    }

    private static int activeCount(FactionSaveData data) {
        int n = 0;
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getWorldData(faction.id().value());
            if (worldData == null) {
                continue;
            }
            for (Caravan c : worldData.caravans()) {
                if (c.active()) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Keeps JobBoard out of this class: only "unassigned" members are drafted. */
    private static final class JobBoardHelper {
        static boolean isFree(MemberProfile profile) {
            return "unassigned".equals(profile.profession());
        }
    }
}
