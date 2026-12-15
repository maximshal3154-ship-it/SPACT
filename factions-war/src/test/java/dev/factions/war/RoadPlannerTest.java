package dev.factions.war;

import dev.factions.war.infra.RoadPlanner;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Planner rules (spec 13.3): slope, water, lava, protected ground, budget. */
public class RoadPlannerTest {

    private static class FlatView implements RoadPlanner.TerrainView {
        final int y;

        FlatView(int y) {
            this.y = y;
        }

        @Override
        public int surfaceY(int x, int z) {
            return y;
        }

        @Override
        public boolean isWater(int x, int z) {
            return false;
        }

        @Override
        public boolean isLava(int x, int z) {
            return false;
        }

        @Override
        public boolean isProtected(int x, int z) {
            return false;
        }
    }

    @Test
    void straightRoadAcrossFlatGround() {
        RoadPlanner.Result r = RoadPlanner.plan(new FlatView(64),
                new BlockPos(0, 64, 0), new BlockPos(8, 64, 0), 1024);
        assertTrue(r.complete);
        assertEquals(9, r.cells.size());
        assertEquals(new BlockPos(0, 64, 0), r.cells.get(0));
        assertEquals(new BlockPos(8, 64, 0), r.cells.get(8));
    }

    @Test
    void lavaIsImpassable() {
        RoadPlanner.TerrainView view = new FlatView(64) {
            @Override
            public boolean isLava(int x, int z) {
                return x == 4;
            }
        };
        RoadPlanner.Result r = RoadPlanner.plan(view,
                new BlockPos(0, 64, 0), new BlockPos(8, 64, 0), 1024);
        assertFalse(r.complete);
        assertTrue(r.cells.isEmpty());
    }

    @Test
    void waterCrossedAtCostNotBlocked() {
        RoadPlanner.TerrainView view = new FlatView(64) {
            @Override
            public boolean isWater(int x, int z) {
                return x == 4;
            }
        };
        RoadPlanner.Result r = RoadPlanner.plan(view,
                new BlockPos(0, 64, 0), new BlockPos(8, 64, 0), 4096);
        assertTrue(r.complete);
        assertTrue(r.cells.stream().anyMatch(p -> p.getX() == 4 && p.getZ() == 0));
    }

    @Test
    void steepCliffRedirectsRoute() {
        RoadPlanner.TerrainView view = new FlatView(64) {
            @Override
            public int surfaceY(int x, int z) {
                return (x == 4 && z == 0) ? 80 : 64;
            }
        };
        RoadPlanner.Result r = RoadPlanner.plan(view,
                new BlockPos(0, 64, 0), new BlockPos(8, 64, 0), 4096);
        assertTrue(r.complete);
        assertTrue(r.cells.stream().noneMatch(p -> p.getX() == 4 && p.getZ() == 0));
    }

    @Test
    void budgetExhaustionReturnsPartialRoute() {
        RoadPlanner.Result r = RoadPlanner.plan(new FlatView(64),
                new BlockPos(0, 64, 0), new BlockPos(1000, 64, 0), 32);
        assertFalse(r.complete);
        assertFalse(r.cells.isEmpty());
        assertTrue(r.cells.get(r.cells.size() - 1).getX() > 0);
    }

    @Test
    void protectedGroundCostsMoreButIsCrossable() {
        RoadPlanner.TerrainView avoiding = new FlatView(64) {
            @Override
            public boolean isProtected(int x, int z) {
                return z == -1;
            }
        };
        RoadPlanner.Result r = RoadPlanner.plan(avoiding,
                new BlockPos(0, 64, 0), new BlockPos(6, 64, 0), 4096);
        assertTrue(r.complete);
        assertTrue(r.cells.stream().noneMatch(p -> p.getZ() == -1));
    }
}
