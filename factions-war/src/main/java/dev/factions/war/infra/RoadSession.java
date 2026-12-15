package dev.factions.war.infra;

import com.mojang.logging.LogUtils;
import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.work.GatherSession;
import dev.factions.war.work.WorkSession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Builder work session that physically lays a planned road (spec 13.3): it
 * walks to the next path cell and replaces real natural ground with the tier's
 * vanilla block, carrying real material from the faction storage. Water cells
 * are bridged with planks; player builds and other-mod blocks are stepped
 * over, never destroyed (spec 35). A loaded chunk is never required ahead of
 * the builder: unloaded cells pause the pass.
 */
public class RoadSession implements WorkSession {

    private static final Logger LOG = LogUtils.getLogger();

    public enum Phase { SCAN, TAKE, GO, PLACE, IDLE }

    private static final int REACH_SQ = 36;
    private static final int CARRY_TARGET = 32;
    private static final int IDLE_RETRY = 100;
    private static final String SKILL = "building";

    private final String factionId;
    private Phase phase = Phase.SCAN;
    @Nullable
    private InfrastructureGraph.Edge edge;
    private String blockId = "";
    private int scanDelay;
    private int idleTicks;
    private int stuckTicks;
    private double lastDist = Double.MAX_VALUE;

    public RoadSession(String factionId) {
        this.factionId = factionId;
    }

    @Override
    public String phaseDebug() {
        return phase.toString();
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return edge != null && edge.builtIndex() < edge.length()
                ? edge.cellAt(edge.builtIndex()) : null;
    }

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried,
                     FactionWorldData worldData) {
        switch (phase) {
            case SCAN -> doScan(server, level, mob, carried, worldData);
            case TAKE -> doTake(server, level, mob, carried, worldData);
            case GO -> doGo(level, mob);
            case PLACE -> doPlace(server, level, mob, profile, carried, worldData);
            case IDLE -> doIdle(mob);
        }
    }

    // --- SCAN ---------------------------------------------------------------

    private void doScan(MinecraftServer server, ServerLevel level, Mob mob,
                        List<ItemStack> carried, FactionWorldData worldData) {
        if (++scanDelay < 10) {
            return;
        }
        scanDelay = 0;
        if (!RoadManager.enabled()) {
            phase = Phase.IDLE;
            return;
        }
        edge = pickEdge(worldData, level.dimension());
        if (edge == null) {
            phase = Phase.IDLE;
            return;
        }
        blockId = RoadManager.tierBlock(FactionsWarConfig.ROAD_TIER_BLOCKS.get(),
                edge.tier());
        dropUnneeded(server, level, mob, carried, worldData);
        stuckTicks = 0;
        phase = carriedMaterial(carried) >= 1 ? Phase.GO : Phase.TAKE;
    }

    @Nullable
    private InfrastructureGraph.Edge pickEdge(FactionWorldData worldData,
                                              net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {
        InfrastructureGraph graph = worldData.infra();
        InfrastructureGraph.Edge best = null;
        for (InfrastructureGraph.Edge e : graph.edges()) {
            if (!e.dim().equals(dim) || !e.needsWork()) {
                continue;
            }
            if (e.builtIndex() < e.length()) {
                return e;
            }
            best = e;
        }
        if (best != null && best.condition() < InfrastructureGraph.REPAIR_THRESHOLD) {
            LOG.info("[road {}->{} @ {}] repair pass started (condition {})",
                    best.from(), best.to(), best.cellAt(0).toShortString(),
                    best.condition());
            best.resetForRebuild();
        }
        return best;
    }

    /** Road builders carry road material only; leftovers go back to storage. */
    private void dropUnneeded(MinecraftServer server, ServerLevel level, Mob mob,
                              List<ItemStack> carried, FactionWorldData worldData) {
        boolean clean = carried.stream().allMatch(s ->
                s.isEmpty() || GatherSession.isCurrency(s)
                        || dev.factions.war.sim.NpcBrain.itemIdOf(s).equals(blockId));
        if (!clean) {
            GatherSession.deliverCarried(server, level, mob, carried, worldData);
        }
    }

    private int carriedMaterial(List<ItemStack> carried) {
        int n = 0;
        for (ItemStack s : carried) {
            if (dev.factions.war.sim.NpcBrain.itemIdOf(s).equals(blockId)) {
                n += s.getCount();
            }
        }
        return n;
    }

    // --- TAKE ---------------------------------------------------------------

    private void doTake(MinecraftServer server, ServerLevel level, Mob mob,
                        List<ItemStack> carried, FactionWorldData worldData) {
        if (carriedMaterial(carried) >= CARRY_TARGET) {
            phase = Phase.GO;
            return;
        }
        ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                mob.blockPosition(), s -> dev.factions.war.sim.NpcBrain.itemIdOf(s)
                        .equals(blockId), CARRY_TARGET - carriedMaterial(carried));
        if (taken == null) {
            phase = Phase.IDLE;
            return;
        }
        carried.add(taken);
        phase = Phase.GO;
    }

    // --- GO -----------------------------------------------------------------

    private void doGo(ServerLevel level, Mob mob) {
        BlockPos cell = edge != null && edge.builtIndex() < edge.length()
                ? edge.cellAt(edge.builtIndex()) : null;
        if (cell == null) {
            phase = Phase.SCAN;
            return;
        }
        BlockPos stand = cell.above();
        double dist = Math.sqrt(stand.distSqr(mob.blockPosition()));
        if (dist * dist <= REACH_SQ) {
            mob.getNavigation().stop();
            stuckTicks = 0;
            lastDist = Double.MAX_VALUE;
            phase = Phase.PLACE;
            return;
        }
        if (stuckTicks % 40 == 0) {
            mob.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(),
                    stand.getZ() + 0.5, 1.0);
        }
        if (dist < lastDist - 0.5) {
            lastDist = dist;
            stuckTicks = 0;
            return;
        }
        lastDist = dist;
        if (++stuckTicks > 250) {
            stuckTicks = 0;
            edge.advance();
        }
    }

    // --- PLACE --------------------------------------------------------------

    private void doPlace(MinecraftServer server, ServerLevel level, Mob mob,
                         MemberProfile profile, List<ItemStack> carried,
                         FactionWorldData worldData) {
        if (edge == null || edge.builtIndex() >= edge.length()) {
            phase = Phase.SCAN;
            return;
        }
        BlockPos cell = edge.cellAt(edge.builtIndex());
        if (!level.isLoaded(cell)) {
            phase = Phase.IDLE;
            return;
        }
        BlockPos pos = cell.below();
        BlockState existing = level.getBlockState(pos);
        Block desired = BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse(blockId));
        Block bridge = BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse(RoadManager.bridgeBlock()));
        if (existing.getBlock() == desired || existing.getBlock() == bridge) {
            edge.advance();
            return;
        }
        boolean water = existing.is(Blocks.WATER);
        if (!water && !isPlaceable(existing)) {
            edge.advance();
            return;
        }
        Block place = water ? bridge : desired;
        if (carriedMaterial(carried) == 0) {
            phase = Phase.TAKE;
            return;
        }
        takeOne(carried);
        level.setBlock(pos, place.defaultBlockState(), 3);
        profile.addSkill(SKILL, 1);
        edge.condition = 100;
        edge.advance();
        if (edge.builtIndex() >= edge.length()) {
            finish(server, worldData);
        }
    }

    /** Natural ground and replaceable plants are roaded; anything else is skipped. */
    private static boolean isPlaceable(BlockState state) {
        return state.canBeReplaced() || RoadManager.isNatural(state.getBlock());
    }

    private void takeOne(List<ItemStack> carried) {
        for (int i = 0; i < carried.size(); i++) {
            ItemStack s = carried.get(i);
            if (dev.factions.war.sim.NpcBrain.itemIdOf(s).equals(blockId)) {
                s.split(1);
                if (s.isEmpty()) {
                    carried.remove(i);
                }
                return;
            }
        }
    }

    private void finish(MinecraftServer server, FactionWorldData worldData) {
        LOG.info("[road {}->{} @ {}] completed ({}, {} cells)",
                edge.from(), edge.to(), edge.cellAt(0).toShortString(),
                edge.tier(), edge.length());
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_BUILDING,
                "faction.road_completed",
                List.of(factionId),
                edge.from() + "->" + edge.to() + " " + edge.tier()
                        + " " + edge.length() + " cells"));
        edge = null;
        phase = Phase.SCAN;
    }

    // --- IDLE ---------------------------------------------------------------

    private void doIdle(Mob mob) {
        mob.getNavigation().stop();
        if (++idleTicks >= IDLE_RETRY) {
            idleTicks = 0;
            phase = Phase.SCAN;
        }
    }
}
