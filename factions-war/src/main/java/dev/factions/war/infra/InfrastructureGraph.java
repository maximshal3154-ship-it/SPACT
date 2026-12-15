package dev.factions.war.infra;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Faction infrastructure graph (spec 13.4): nodes are real places (town hall,
 * castle, storage, mine entrances, farms, outposts), edges are roads NPC
 * builders physically laid in the world. Every edge keeps its real block path,
 * so repair and upgrade passes can verify the actual blocks, and a load
 * counter grows as NPCs walk the route (spec 13.2). Pure data + rules; the
 * world is only touched by RoadSession and RoadManager.
 */
public class InfrastructureGraph {

    public enum Tier {
        TRAIL, ROAD, PAVED;

        @Nullable
        public static Tier parse(String s) {
            try {
                return valueOf(s.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }

        public Tier next() {
            return this == TRAIL ? ROAD : PAVED;
        }

        public boolean isTop() {
            return this == PAVED;
        }
    }

    public static final class Node {
        final String id;
        final ResourceKey<Level> dim;
        final BlockPos pos;
        final String kind;

        public Node(String id, ResourceKey<Level> dim, BlockPos pos, String kind) {
            this.id = id;
            this.dim = dim;
            this.pos = pos.immutable();
            this.kind = kind;
        }

        public String id() {
            return id;
        }

        public ResourceKey<Level> dim() {
            return dim;
        }

        public BlockPos pos() {
            return pos;
        }

        public String kind() {
            return kind;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            tag.putString("dim", dim.location().toString());
            tag.put("pos", LongTag.valueOf(pos.asLong()));
            tag.putString("kind", kind);
            return tag;
        }

        @Nullable
        static Node load(CompoundTag tag) {
            try {
                ResourceKey<Level> dim = ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION,
                        ResourceLocation.parse(tag.getString("dim")));
                return new Node(tag.getString("id"), dim,
                        BlockPos.of(tag.getLong("pos")), tag.getString("kind"));
            } catch (Exception ex) {
                return null;
            }
        }
    }

    public static final class Edge {
        final ResourceKey<Level> dim;
        final String from;
        final String to;
        Tier tier;
        List<Long> path;
        int builtIndex;
        int condition = 100;
        long load;

        Edge(ResourceKey<Level> dim, String from, String to, Tier tier, List<Long> path) {
            this.dim = dim;
            this.from = from;
            this.to = to;
            this.tier = tier;
            this.path = List.copyOf(path);
        }

        public ResourceKey<Level> dim() {
            return dim;
        }

        public String from() {
            return from;
        }

        public String to() {
            return to;
        }

        public Tier tier() {
            return tier;
        }

        public int condition() {
            return condition;
        }

        public long load() {
            return load;
        }

        public int builtIndex() {
            return builtIndex;
        }

        public int length() {
            return path.size();
        }

        /** Whether builders still have cells to lay or repair on this edge. */
        public boolean needsWork() {
            return builtIndex < path.size() || condition < REPAIR_THRESHOLD;
        }

        public BlockPos cellAt(int i) {
            return BlockPos.of(path.get(i));
        }

        void advance() {
            if (builtIndex < path.size()) {
                builtIndex++;
            }
        }

        void resetForRebuild() {
            builtIndex = 0;
            condition = 100;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("dim", dim.location().toString());
            tag.putString("from", from);
            tag.putString("to", to);
            tag.putString("tier", tier.name());
            tag.putInt("built", builtIndex);
            tag.putInt("condition", condition);
            tag.putLong("load", load);
            ListTag cells = new ListTag();
            for (Long p : path) {
                cells.add(LongTag.valueOf(p));
            }
            tag.put("path", cells);
            return tag;
        }

        @Nullable
        static Edge load(CompoundTag tag) {
            try {
                ResourceKey<Level> dim = ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION,
                        ResourceLocation.parse(tag.getString("dim")));
                Tier tier = Tier.parse(tag.getString("tier"));
                if (tier == null || tag.getString("from").isBlank()
                        || tag.getString("to").isBlank()) {
                    return null;
                }
                ListTag cells = tag.getList("path", Tag.TAG_LONG);
                List<Long> path = new ArrayList<>(cells.size());
                for (int i = 0; i < cells.size(); i++) {
                    if (cells.get(i) instanceof LongTag lt) {
                        path.add(lt.getAsLong());
                    }
                }
                Edge edge = new Edge(dim, tag.getString("from"), tag.getString("to"),
                        tier, path);
                edge.builtIndex = Math.max(0, Math.min(path.size(), tag.getInt("built")));
                edge.condition = Math.max(0, Math.min(100, tag.getInt("condition")));
                edge.load = Math.max(0, tag.getLong("load"));
                return edge;
            } catch (Exception ex) {
                return null;
            }
        }
    }

    /** Complete edges at or below this condition are treated as needing repair. */
    public static final int REPAIR_THRESHOLD = 90;
    /** Walking within this many blocks of a road counts as using it (spec 13.2). */
    public static final int USE_RADIUS_SQ = 6 * 6;

    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final List<Edge> edges = new ArrayList<>();

    public boolean addNode(String id, ResourceKey<Level> dim, BlockPos pos, String kind) {
        if (id == null || id.isBlank()) {
            return false;
        }
        nodes.put(id, new Node(id, dim, pos.immutable(), kind));
        return true;
    }

    @Nullable
    public Node node(String id) {
        return nodes.get(id);
    }

    public List<Node> nodes() {
        return new ArrayList<>(nodes.values());
    }

    public List<Edge> edges() {
        return edges;
    }

    @Nullable
    public Node nearestNode(ResourceKey<Level> dim, BlockPos pos) {
        Node best = null;
        double bestDist = Double.MAX_VALUE;
        for (Node n : nodes.values()) {
            if (!n.dim.equals(dim)) {
                continue;
            }
            double d = n.pos.distSqr(pos);
            if (d < bestDist) {
                bestDist = d;
                best = n;
            }
        }
        return best;
    }

    /** Connects two nodes with a planned road; the caller supplies the real path. */
    @Nullable
    public Edge connect(ResourceKey<Level> dim, String fromId, String toId,
                        Tier tier, List<BlockPos> path) {
        if (!nodes.containsKey(fromId) || !nodes.containsKey(toId) || path.isEmpty()) {
            return null;
        }
        if (edgeBetween(dim, fromId, toId) != null) {
            return null;
        }
        List<Long> packed = new ArrayList<>(path.size());
        for (BlockPos p : path) {
            packed.add(p.asLong());
        }
        Edge edge = new Edge(dim, fromId, toId, tier, packed);
        edges.add(edge);
        return edge;
    }

    @Nullable
    public Edge edge(int index) {
        return index >= 0 && index < edges.size() ? edges.get(index) : null;
    }

    @Nullable
    public Edge edgeBetween(ResourceKey<Level> dim, String a, String b) {
        for (Edge e : edges) {
            if (e.dim.equals(dim)
                    && (e.from.equals(a) && e.to.equals(b)
                    || e.from.equals(b) && e.to.equals(a))) {
                return e;
            }
        }
        return null;
    }

    public boolean removeEdge(int index) {
        return index >= 0 && index < edges.size() && edges.remove(index) != null;
    }

    /**
     * Movement logging (spec 13.2): NPCs walking near a road load it; enough
     * load earns an upgrade to the next tier. {@code maxCells} bounds the cost.
     */
    public void recordUse(ResourceKey<Level> dim, BlockPos pos, int maxCells) {
        for (Edge e : edges) {
            if (!e.dim.equals(dim)) {
                continue;
            }
            int step = Math.max(1, e.path.size() / 32);
            int checked = 0;
            for (int i = 0; i < e.path.size() && checked < maxCells; i += step) {
                checked++;
                if (BlockPos.of(e.path.get(i)).distSqr(pos) <= USE_RADIUS_SQ) {
                    e.load++;
                    break;
                }
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag nodeTags = new ListTag();
        for (Node n : nodes.values()) {
            nodeTags.add(n.save());
        }
        tag.put("nodes", nodeTags);
        ListTag edgeTags = new ListTag();
        for (Edge e : edges) {
            edgeTags.add(e.save());
        }
        tag.put("edges", edgeTags);
        return tag;
    }

    public static InfrastructureGraph load(CompoundTag tag) {
        InfrastructureGraph graph = new InfrastructureGraph();
        ListTag nodeTags = tag.getList("nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < nodeTags.size(); i++) {
            Node n = Node.load(nodeTags.getCompound(i));
            if (n != null) {
                graph.nodes.put(n.id, n);
            }
        }
        ListTag edgeTags = tag.getList("edges", Tag.TAG_COMPOUND);
        for (int i = 0; i < edgeTags.size(); i++) {
            Edge e = Edge.load(edgeTags.getCompound(i));
            if (e != null && graph.nodes.containsKey(e.from)
                    && graph.nodes.containsKey(e.to)) {
                graph.edges.add(e);
            }
        }
        return graph;
    }
}
