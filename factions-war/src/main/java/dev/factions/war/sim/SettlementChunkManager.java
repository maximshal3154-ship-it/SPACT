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
