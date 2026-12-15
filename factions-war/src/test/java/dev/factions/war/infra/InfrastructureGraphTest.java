package dev.factions.war.infra;

import dev.factions.war.infra.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Infrastructure graph data rules (spec 13.4) and NBT roundtrip (spec 33). */
public class InfrastructureGraphTest {

    private static ResourceKey<Level> dim() {
        return ResourceKey.create(Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse("minecraft:overworld"));
    }

    private static InfrastructureGraph sample() {
        InfrastructureGraph g = new InfrastructureGraph();
        g.addNode("hall", dim(), new BlockPos(0, 64, 0), "TOWNHALL");
        g.addNode("keep", dim(), new BlockPos(20, 64, 20), "CASTLE");
        List<BlockPos> path = IntStream.rangeClosed(0, 20)
                .mapToObj(i -> new BlockPos(i, 64, i)).toList();
        g.connect(dim(), "hall", "keep", InfrastructureGraph.Tier.TRAIL, path);
        return g;
    }

    @Test
    void connectKeepsNodesAndPath() {
        InfrastructureGraph g = sample();
        assertEquals(2, g.nodes().size());
        InfrastructureGraph.Edge e = g.edges().get(0);
        assertEquals("hall", e.from());
        assertEquals("keep", e.to());
        assertEquals(21, e.length());
        assertEquals(new BlockPos(5, 64, 5), e.cellAt(5));
    }

    @Test
    void duplicateConnectionRejected() {
        InfrastructureGraph g = sample();
        List<BlockPos> path = List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 1));
        assertNull(g.connect(dim(), "keep", "hall", InfrastructureGraph.Tier.ROAD, path));
        assertEquals(1, g.edges().size());
    }

    @Test
    void needsWorkTracksProgressAndCondition() {
        InfrastructureGraph g = sample();
        InfrastructureGraph.Edge e = g.edges().get(0);
        assertTrue(e.needsWork());
        IntStream.range(0, e.length()).forEach(i -> e.advance());
        e.condition = 100;
        assertTrue(!e.needsWork());
        e.condition = 50;
        assertTrue(e.needsWork());
    }

    @Test
    void recordUseCountsNearbyPassesOnly() {
        InfrastructureGraph g = sample();
        InfrastructureGraph.Edge e = g.edges().get(0);
        g.recordUse(dim(), new BlockPos(10, 65, 10), 64);
        assertEquals(1, e.load());
        g.recordUse(dim(), new BlockPos(500, 65, 500), 64);
        assertEquals(1, e.load());
    }

    @Test
    void nbtRoundtripKeepsNodesEdgesAndProgress() {
        InfrastructureGraph g = sample();
        InfrastructureGraph.Edge e = g.edges().get(0);
        e.advance();
        e.advance();
        e.load = 7;
        e.condition = 95;
        CompoundTag tag = g.save();
        InfrastructureGraph copy = InfrastructureGraph.load(tag);
        assertEquals(2, copy.nodes().size());
        assertEquals(1, copy.edges().size());
        InfrastructureGraph.Edge ce = copy.edges().get(0);
        assertEquals(2, ce.builtIndex());
        assertEquals(7, ce.load());
        assertEquals(95, ce.condition());
        assertEquals(InfrastructureGraph.Tier.TRAIL, ce.tier());
        assertNotNull(copy.node("hall"));
        assertSame(copy.nodes().size(), copy.nodes().size());
        assertEquals(new BlockPos(0, 64, 0), copy.node("hall").pos());
    }

    @Test
    void edgesWithoutKnownNodesDroppedOnLoad() {
        InfrastructureGraph g = sample();
        CompoundTag tag = g.save();
        tag.getList("nodes", 10).remove(0);
        InfrastructureGraph copy = InfrastructureGraph.load(tag);
        assertEquals(1, copy.nodes().size());
        assertEquals(0, copy.edges().size());
    }
}
