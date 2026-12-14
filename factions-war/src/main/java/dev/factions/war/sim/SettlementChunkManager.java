package dev.factions.war.sim;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MembershipAttachments;
import dev.factions.war.population.PopulationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Map;

/**
 * Settlement chunk loading (spec 32): while a faction member is at the
 * settlement anchor and a player is nearby, the settlement chunks keep
 * entity-ticking via a vanilla region ticket. The ticket expires on its own
 * shortly after the conditions stop being met, so nothing is loaded forever.
 */
public final class SettlementChunkManager {

    private static final TicketType<ChunkPos> TICKET = TicketType.create(
            "factionswar_settlement", Comparator.comparingLong(ChunkPos::toLong), 600);

    private static final TicketType<ChunkPos> WORKER_TICKET = TicketType.create(
            "factionswar_worker", Comparator.comparingLong(ChunkPos::toLong), 600);

    private SettlementChunkManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.SETTLEMENT_CHUNKS_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        int npcRadiusSq = FactionsWarConfig.SETTLEMENT_NPC_RADIUS.get()
                * FactionsWarConfig.SETTLEMENT_NPC_RADIUS.get();
        int playerRadiusSq = FactionsWarConfig.SETTLEMENT_PLAYER_RADIUS.get()
                * FactionsWarConfig.SETTLEMENT_PLAYER_RADIUS.get();
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
            loadSettlement(server, worldData, npcRadiusSq, playerRadiusSq);
        }
        loadWorkers(server);
    }

    /**
     * A working NPC must never step into a frozen (loaded but not
     * entity-ticking) chunk: vanilla freezes mob AI outside ticking chunks,
     * which left builders stranded mid-journey. Ticket a 3x3 entity-ticking
     * area around every NPC with an active work session; the ticket expires
     * on its own shortly after the session ends.
     */
    private static void loadWorkers(MinecraftServer server) {
        for (NpcBrain brain : BrainManager.brains()) {
            if (!brain.isWorking()) {
                continue;
            }
            Mob mob = findMob(server, brain.entityId());
            if (mob == null || !mob.isAlive()
                    || !(mob.level() instanceof ServerLevel level)) {
                continue;
            }
            ChunkPos cp = mob.chunkPosition();
            level.getChunkSource().addRegionTicket(WORKER_TICKET, cp, 2, cp);
        }
    }

    @Nullable
    private static Mob findMob(MinecraftServer server, java.util.UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
                return mob;
            }
        }
        return null;
    }

    private static void loadSettlement(MinecraftServer server, FactionWorldData worldData,
                                       int npcRadiusSq, int playerRadiusSq) {
        Map.Entry<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, BlockPos> anchor =
                PopulationManager.findLoadedStorage(server, worldData);
        if (anchor == null) {
            return;
        }
        ServerLevel level = server.getLevel(anchor.getKey());
        if (level == null) {
            return;
        }
        BlockPos center = anchor.getValue();
        boolean memberNear = false;
        for (Mob mob : level.getEntitiesOfClass(Mob.class,
                AABB.ofSize(center.getCenter(), Math.sqrt(npcRadiusSq) * 2, 64,
                        Math.sqrt(npcRadiusSq) * 2))) {
            if (mob.isAlive() && mob.blockPosition().distSqr(center) <= npcRadiusSq
                    && factionOf(mob, worldData)) {
                memberNear = true;
                break;
            }
        }
        if (!memberNear) {
            return;
        }
        boolean playerNear = false;
        for (var player : level.players()) {
            if (player.blockPosition().distSqr(center) <= playerRadiusSq) {
                playerNear = true;
                break;
            }
        }
        if (!playerNear) {
            return;
        }
        ChunkPos chunkPos = new ChunkPos(center);
        level.getChunkSource().addRegionTicket(TICKET, chunkPos, 2, chunkPos);
    }

    private static boolean factionOf(Mob mob, FactionWorldData worldData) {
        return MembershipAttachments.get(mob).present();
    }
}
