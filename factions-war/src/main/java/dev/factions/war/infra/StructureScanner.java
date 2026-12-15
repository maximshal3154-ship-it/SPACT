package dev.factions.war.infra;

import com.mojang.logging.LogUtils;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Structure registry (spec 24.1): slowly scans cubes around faction anchors
 * (storages and claimed beds) and records which functional vanilla blocks
 * (furnaces, smokers, blast furnaces, crafting tables, anvils) really exist in
 * the world. No new blocks are added; the registry is internal world data so
 * NPCs can find and use player-built stations instead of blind radius scans.
 * Stale entries are pruned only when their cube is rescanned.
 */
public final class StructureScanner {

    private static final Logger LOG = LogUtils.getLogger();

    public static final String FURNACE = "furnace";
    public static final String SMOKER = "smoker";
    public static final String BLAST_FURNACE = "blast_furnace";
    public static final String CRAFTING_TABLE = "crafting_table";
    public static final String ANVIL = "anvil";

    private static final int SCAN_BUDGET = 2048;
    private static final Map<String, Cursor> CURSORS = new HashMap<>();

    private static final class Cursor {
        int anchorIndex;
        int offset;
    }

    private StructureScanner() {
    }

    @Nullable
    public static String kindOf(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.SMOKER) {
            return SMOKER;
        }
        if (block == Blocks.BLAST_FURNACE) {
            return BLAST_FURNACE;
        }
        if (block instanceof FurnaceBlock) {
            return FURNACE;
        }
        if (block instanceof CraftingTableBlock) {
            return CRAFTING_TABLE;
        }
        if (block instanceof AnvilBlock) {
            return ANVIL;
        }
        return null;
    }

    public static void tick(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            scanFaction(server, faction.id().value(),
                    data.getOrCreateWorldData(faction.id().value()));
        }
    }

    private static void scanFaction(MinecraftServer server, String factionId,
                                    FactionWorldData worldData) {
        List<Map.Entry<ResourceKey<Level>, BlockPos>> anchors = anchorsOf(worldData);
        if (anchors.isEmpty()) {
            CURSORS.remove(factionId);
            return;
        }
        Cursor cur = CURSORS.computeIfAbsent(factionId, k -> new Cursor());
        if (cur.anchorIndex >= anchors.size()) {
            cur.anchorIndex = 0;
            cur.offset = 0;
        }
        Map.Entry<ResourceKey<Level>, BlockPos> anchor = anchors.get(cur.anchorIndex);
        ServerLevel level = server.getLevel(anchor.getKey());
        if (level == null) {
            cur.anchorIndex = (cur.anchorIndex + 1) % anchors.size();
            cur.offset = 0;
            return;
        }
        int radius = FactionsWarConfig.STRUCTURE_SCAN_RADIUS.get();
        int side = 2 * radius + 1;
        int sideSq = side * side;
        int cube = side * sideSq;
        int offset = cur.offset;
        int budget = SCAN_BUDGET;
        int registered = 0;
        int pruned = 0;
        while (budget-- > 0 && offset < cube) {
            int layer = offset / sideSq;
            int rest = offset % sideSq;
            int x = rest / side - radius;
            int z = rest % side - radius;
            int dy = layer == 0 ? 0 : (layer % 2 == 1 ? (layer + 1) / 2 : -layer / 2);
            offset++;
            BlockPos pos = anchor.getValue().offset(x, dy, z);
            if (!level.isLoaded(pos)) {
                continue;
            }
            String kind = kindOf(level.getBlockState(pos));
            String known = worldData.structureAt(anchor.getKey(), pos);
            if (kind != null && known == null) {
                worldData.addStructure(anchor.getKey(), pos, kind);
                registered++;
            } else if (kind == null && known != null) {
                worldData.removeStructure(anchor.getKey(), pos);
                pruned++;
            }
        }
        if ((registered > 0 || pruned > 0) && FactionsWarConfig.DEBUG_LOGGING.get()) {
            LOG.info("[structures {}] +{} -{} around {}", factionId, registered, pruned,
                    anchor.getValue().toShortString());
        }
        if (offset >= cube) {
            cur.offset = 0;
            cur.anchorIndex = (cur.anchorIndex + 1) % anchors.size();
        } else {
            cur.offset = offset;
        }
    }

    private static List<Map.Entry<ResourceKey<Level>, BlockPos>> anchorsOf(
            FactionWorldData worldData) {
        List<Map.Entry<ResourceKey<Level>, BlockPos>> anchors = new ArrayList<>();
        for (Map.Entry<ResourceKey<Level>, Set<BlockPos>> e : worldData.allStorages().entrySet()) {
            for (BlockPos p : e.getValue()) {
                anchors.add(Map.entry(e.getKey(), p.immutable()));
            }
        }
        for (Map.Entry<ResourceKey<Level>, ? extends Map<BlockPos, ?>> e :
                worldData.allBedClaims().entrySet()) {
            for (BlockPos p : e.getValue().keySet()) {
                anchors.add(Map.entry(e.getKey(), p.immutable()));
            }
        }
        return anchors;
    }

    /**
     * Nearest registered station of one of the given kinds, verified against
     * the live world. Stale entries are skipped, not removed (pruning happens
     * in the scan pass).
     */
    @Nullable
    public static BlockPos nearest(ServerLevel level, FactionWorldData worldData,
                                   BlockPos near, double maxDistSq, String... kinds) {
        BlockPos best = null;
        double bestDist = maxDistSq;
        for (Map.Entry<BlockPos, String> e : worldData.structuresByDim()
                .getOrDefault(level.dimension(), Map.of()).entrySet()) {
            if (!kindMatches(kinds, e.getValue())) {
                continue;
            }
            BlockPos pos = e.getKey();
            double d = pos.distSqr(near);
            if (d >= bestDist || !level.isLoaded(pos)) {
                continue;
            }
            if (!kindMatches(kinds, kindOf(level.getBlockState(pos)))) {
                continue;
            }
            bestDist = d;
            best = pos;
        }
        return best;
    }

    private static boolean kindMatches(String[] kinds, @Nullable String kind) {
        if (kind == null) {
            return false;
        }
        for (String k : kinds) {
            if (k.equals(kind)) {
                return true;
            }
        }
        return false;
    }

    public static int count(FactionWorldData worldData, String kind) {
        int n = 0;
        for (Map<BlockPos, String> byPos : worldData.structuresByDim().values()) {
            for (String k : byPos.values()) {
                if (k.equals(kind)) {
                    n++;
                }
            }
        }
        return n;
    }
}
