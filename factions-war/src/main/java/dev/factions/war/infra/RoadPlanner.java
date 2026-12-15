package dev.factions.war.infra;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Road planner (spec 13.3): A* over surface columns. Costs grow with slope,
 * water crossings and protected ground; lava is impassable. The search runs on
 * an abstract {@link TerrainView} so it is unit-testable without a world; the
 * world-backed view is created by RoadManager. Node budget bounds the work
 * (spec 34); on exhaustion the best partial route is returned.
 */
public final class RoadPlanner {

    public interface TerrainView {
        int surfaceY(int x, int z);

        boolean isWater(int x, int z);

        boolean isLava(int x, int z);

        /** Player builds, other-mod machinery and the like are not crossed. */
        boolean isProtected(int x, int z);
    }

    public static final class Result {
        public final List<BlockPos> cells;
        public final boolean complete;

        Result(List<BlockPos> cells, boolean complete) {
            this.cells = cells;
            this.complete = complete;
        }
    }

    private static final double SQRT2 = Math.sqrt(2);
    private static final double WATER_COST = 6.0;
    private static final double PROTECTED_COST = 50.0;
    private static final double SLOPE_COST = 0.6;
    private static final int MAX_STEP = 3;

    private RoadPlanner() {
    }

    public static Result plan(TerrainView view, BlockPos from, BlockPos to, int nodeBudget) {
        long startKey = key(from.getX(), from.getZ());
        long goalKey = key(to.getX(), to.getZ());
        int margin = Math.max(16, Math.max(Math.abs(to.getX() - from.getX()),
                Math.abs(to.getZ() - from.getZ())) / 4);
        int minX = Math.min(from.getX(), to.getX()) - margin;
        int maxX = Math.max(from.getX(), to.getX()) + margin;
        int minZ = Math.min(from.getZ(), to.getZ()) - margin;
        int maxZ = Math.max(from.getZ(), to.getZ()) + margin;
        if (startKey == goalKey) {
            return new Result(List.of(surfaceCell(view, from.getX(), from.getZ())), true);
        }
        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<Long, Double> gScore = new HashMap<>();
        Map<Long, Long> cameFrom = new HashMap<>();
        gScore.put(startKey, 0.0);
        open.add(new Node(startKey, heuristic(view, from.getX(), from.getZ(),
                to.getX(), to.getZ())));
        long bestKey = startKey;
        double bestH = open.peek().h;
        int expanded = 0;
        while (!open.isEmpty() && expanded < nodeBudget) {
            Node current = open.poll();
            if (current.key == goalKey) {
                return new Result(reconstruct(view, cameFrom, current.key, startKey), true);
            }
            expanded++;
            double h = heuristic(view, xOf(current.key), zOf(current.key),
                    to.getX(), to.getZ());
            if (h < bestH) {
                bestH = h;
                bestKey = current.key;
            }
            int cx = xOf(current.key);
            int cz = zOf(current.key);
            int cy = view.surfaceY(cx, cz);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    int nx = cx + dx;
                    int nz = cz + dz;
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) {
                        continue;
                    }
                    long nk = key(nx, nz);
                    if (view.isLava(nx, nz)) {
                        continue;
                    }
                    int ny = view.surfaceY(nx, nz);
                    int slope = Math.abs(ny - cy);
                    if (slope > MAX_STEP) {
                        continue;
                    }
                    double step = (dx != 0 && dz != 0 ? SQRT2 : 1.0)
                            * (1.0 + SLOPE_COST * slope);
                    if (view.isWater(nx, nz)) {
                        step += WATER_COST;
                    }
                    if (view.isProtected(nx, nz)) {
                        step += PROTECTED_COST;
                    }
                    double ng = gScore.get(current.key) + step;
                    Double old = gScore.get(nk);
                    if (old != null && old <= ng) {
                        continue;
                    }
                    gScore.put(nk, ng);
                    cameFrom.put(nk, current.key);
                    open.add(new Node(nk, heuristic(view, nx, nz, to.getX(), to.getZ())));
                }
            }
        }
        if (open.isEmpty()) {
            return new Result(List.of(), false);
        }
        if (!gScore.containsKey(bestKey)) {
            return new Result(List.of(), false);
        }
        return new Result(reconstruct(view, cameFrom, bestKey, startKey), false);
    }

    private static List<BlockPos> reconstruct(TerrainView view, Map<Long, Long> cameFrom,
                                              long endKey, long startKey) {
        List<BlockPos> cells = new ArrayList<>();
        cells.add(surfaceCell(view, xOf(endKey), zOf(endKey)));
        long key = endKey;
        while (key != startKey) {
            Long prev = cameFrom.get(key);
            if (prev == null) {
                break;
            }
            cells.add(surfaceCell(view, xOf(prev), zOf(prev)));
            key = prev;
        }
        Collections.reverse(cells);
        return cells;
    }

    private static BlockPos surfaceCell(TerrainView view, int x, int z) {
        return new BlockPos(x, view.surfaceY(x, z), z);
    }

    private static double heuristic(TerrainView view, int x, int z, int tx, int tz) {
        int dx = tx - x;
        int dz = tz - z;
        return Math.sqrt((double) dx * dx + (double) dz * dz);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static int xOf(long key) {
        return (int) (key >> 32);
    }

    private static int zOf(long key) {
        return (int) key;
    }

    private static final class Node implements Comparable<Node> {
        final long key;
        final double h;

        Node(long key, double h) {
            this.key = key;
            this.h = h;
        }

        @Override
        public int compareTo(@Nullable Node other) {
            return Double.compare(h, other == null ? 0 : other.h);
        }
    }
}
