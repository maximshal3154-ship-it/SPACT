package dev.factions.war.infra;

import com.mojang.logging.LogUtils;
import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Road upkeep (spec 13.5): periodic passes verify completed roads against the
 * real blocks (condition drops when the world differs), queue upgrades when
 * usage load earns the next tier, and expose planning helpers. The planner
 * itself is pure A* (RoadPlanner); this class bridges it to the world.
 */
public final class RoadManager {

    private static final Logger LOG = LogUtils.getLogger();

    public static final String STARTED = "started";
    public static final String NO_PATH = "no_path";
    public static final String EXISTS = "exists";
    public static final String DISABLED = "disabled";

    private static final Map<String, Integer> REPAIR_CURSOR = new HashMap<>();

    private RoadManager() {
    }

    /** Vanilla block id one tier of road is built from (config, spec 13.1). */
    public static String tierBlock(String config, InfrastructureGraph.Tier tier) {
        String[] parts = config.split(",");
        int i = Math.min(tier.ordinal(), parts.length - 1);
        String id = parts[i].trim();
        return id.isEmpty() || !id.startsWith("minecraft:")
                ? "minecraft:coarse_dirt" : id;
    }

    public static String bridgeBlock() {
        return FactionsWarConfig.ROAD_BRIDGE_BLOCK.get();
    }

    /** World-backed terrain view for the planner (protected = not natural ground). */
    public static RoadPlanner.TerrainView view(ServerLevel level) {
        return new RoadPlanner.TerrainView() {
            @Override
            public int surfaceY(int x, int z) {
                return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            }

            @Override
            public boolean isWater(int x, int z) {
                return top(level, x, z).is(Blocks.WATER);
            }

            @Override
            public boolean isLava(int x, int z) {
                return top(level, x, z).is(Blocks.LAVA);
            }

            @Override
            public boolean isProtected(int x, int z) {
                return !isNatural(top(level, x, z).getBlock());
            }
        };
    }

    private static net.minecraft.world.level.block.state.BlockState top(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        return level.getBlockState(new BlockPos(x, Math.max(level.getMinBuildHeight(), y - 1), z));
    }

    static boolean isNatural(Block block) {
        return block == Blocks.GRASS_BLOCK || block == Blocks.DIRT
                || block == Blocks.COARSE_DIRT || block == Blocks.PODZOL
                || block == Blocks.MYCELIUM || block == Blocks.DIRT_PATH
                || block == Blocks.STONE || block == Blocks.GRANITE
                || block == Blocks.DIORITE || block == Blocks.ANDESITE
                || block == Blocks.SAND || block == Blocks.RED_SAND
                || block == Blocks.GRAVEL || block == Blocks.SANDSTONE
                || block == Blocks.SNOW_BLOCK || block == Blocks.ICE
                || block == Blocks.PACKED_ICE || block == Blocks.WATER
                || block == Blocks.LAVA || block == Blocks.SHORT_GRASS
                || block == Blocks.TALL_GRASS || block == Blocks.MOSS_BLOCK;
    }

    public static boolean enabled() {
        return FactionsWarConfig.ROADS_ENABLED.get();
    }

    /** Any road in this dimension still needs building or repair. */
    public static boolean hasWork(FactionWorldData worldData,
                                  net.minecraft.resources.ResourceKey<Level> dim) {
        if (!enabled()) {
            return false;
        }
        for (InfrastructureGraph.Edge e : worldData.infra().edges()) {
            if (e.dim().equals(dim) && e.needsWork()) {
                return true;
            }
        }
        return false;
    }

    /** Periodic upkeep pass (called from BrainManager). */
    public static void tick(MinecraftServer server) {
        if (!enabled()) {
            return;
        }
        int scan = FactionsWarConfig.ROAD_REPAIR_SCAN.get();
        long upgradeLoad = FactionsWarConfig.ROAD_UPGRADE_LOAD.get();
        FactionSaveData data = FactionManager.data(server);
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
            InfrastructureGraph graph = worldData.infra();
            List<InfrastructureGraph.Edge> edges = graph.edges();
            for (int i = 0; i < edges.size(); i++) {
                InfrastructureGraph.Edge e = edges.get(i);
                ServerLevel level = server.getLevel(e.dim());
                if (level == null) {
                    continue;
                }
                if (e.builtIndex() >= e.length()) {
                    scanCondition(level, worldData, faction.id().value(), i, e, scan);
                }
                if (e.load() >= upgradeLoad && !e.tier().isTop()) {
                    InfrastructureGraph.Tier was = e.tier();
                    e.tier = e.tier().next();
                    e.resetForRebuild();
                    e.load = 0;
                    LOG.info("[road {}->{} @ {}] upgraded to {} after heavy use",
                            e.from(), e.to(), e.cellAt(0).toShortString(), e.tier());
                    data.addChronicleEvent(new ChronicleEvent(
                            server.overworld().getGameTime(),
                            ChronicleEvent.TYPE_BUILDING,
                            "faction.road_upgraded",
                            List.of(faction.id().value()),
                            e.from() + "->" + e.to() + " " + was + "->" + e.tier()));
                }
            }
        }
    }

    private static void scanCondition(ServerLevel level, FactionWorldData worldData,
                                      String factionId, int index,
                                      InfrastructureGraph.Edge e, int scan) {
        Block expected = BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse(tierBlock(FactionsWarConfig.ROAD_TIER_BLOCKS.get(),
                        e.tier())));
        Block bridge = BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse(FactionsWarConfig.ROAD_BRIDGE_BLOCK.get()));
        String key = factionId + "#" + index;
        int offset = REPAIR_CURSOR.merge(key, scan, Integer::sum);
        int size = e.length();
        if (offset >= size) {
            REPAIR_CURSOR.put(key, 0);
            offset = 0;
        }
        int checked = 0;
        int ok = 0;
        for (int n = 0; n < size && checked < scan; n++) {
            int i = (offset + n) % size;
            checked++;
            BlockPos pos = e.cellAt(i).below();
            if (!level.isLoaded(pos)) {
                continue;
            }
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
            Block actual = st.getBlock();
            if (actual == expected || actual == bridge
                    || !(st.canBeReplaced() || isNatural(actual))) {
                ok++;
            }
        }
        if (checked > 0) {
            e.condition = ok * 100 / checked;
            if (e.condition < InfrastructureGraph.REPAIR_THRESHOLD) {
                LOG.info("[road {}->{} @ {}] condition {} ({}), builders sent to repair",
                        e.from(), e.to(), e.cellAt(0).toShortString(),
                        e.condition, e.tier());
            }
        }
    }

    /**
     * Plans a road between two surface points (spec 13.3), registers waypoints
     * for the ends and queues the edge for builders. Partial routes (budget
     * exhausted) are still built — the road simply ends closer to the goal.
     */
    public static String planRoad(MinecraftServer server, Faction faction,
                                  FactionWorldData worldData, ServerLevel level,
                                  BlockPos from, BlockPos to,
                                  InfrastructureGraph.Tier tier) {
        if (!enabled()) {
            return DISABLED;
        }
        InfrastructureGraph graph = worldData.infra();
        RoadPlanner.TerrainView terrain = view(level);
        RoadPlanner.Result result = RoadPlanner.plan(terrain,
                surface(terrain, from), surface(terrain, to),
                FactionsWarConfig.PATHFIND_NODE_BUDGET.get());
        if (result.cells.isEmpty()) {
            return NO_PATH;
        }
        String fromId = waypoint(graph, level, from, null);
        String toId = waypoint(graph, level, to, fromId);
        if (fromId == null || toId == null || fromId.equals(toId)) {
            return NO_PATH;
        }
        InfrastructureGraph.Edge edge = graph.connect(level.dimension(),
                fromId, toId, tier, result.cells);
        if (edge == null) {
            return EXISTS;
        }
        LOG.info("[road {}->{} @ {}] planned {} cells (tier {}, complete: {})",
                fromId, toId, edge.cellAt(0).toShortString(), edge.length(),
                tier, result.complete);
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_BUILDING,
                "faction.road_planned",
                List.of(faction.id().value()),
                fromId + "->" + toId + " " + tier + " " + edge.length() + " cells"));
        return STARTED;
    }

    @Nullable
    private static BlockPos surface(RoadPlanner.TerrainView view, BlockPos pos) {
        return new BlockPos(pos.getX(), view.surfaceY(pos.getX(), pos.getZ()), pos.getZ());
    }

    /** Reuses a nearby node or registers a new waypoint for the road end. */
    @Nullable
    private static String waypoint(InfrastructureGraph graph, ServerLevel level,
                                   BlockPos pos, @Nullable String excludeId) {
        InfrastructureGraph.Node near = graph.nearestNode(level.dimension(), pos);
        if (near != null && !near.id().equals(excludeId)
                && near.pos().distSqr(pos) <= 16 * 16) {
            return near.id();
        }
        String id = "wp_" + pos.getX() + "_" + pos.getZ();
        if (id.equals(excludeId)) {
            id = id + "_b";
        }
        return graph.addNode(id, level.dimension(), pos, "WAYPOINT") ? id : null;
    }
}
