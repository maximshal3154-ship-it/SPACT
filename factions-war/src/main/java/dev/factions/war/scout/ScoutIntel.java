package dev.factions.war.scout;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Faction-wide scouting knowledge (stage 20.3). Scouts physically travel and
 * record what they see; the whole civilization benefits. All stores are
 * bounded; persisted in faction world data.
 *
 * <p>Knowledge recorded:</p>
 * <ul>
 *   <li><b>Explored chunks</b> — chunk keys the civilization has seen.</li>
 *   <li><b>Foreign settlements</b> — discovered positions of other factions'
 *   storages/settlement anchors.</li>
 *   <li><b>Danger areas</b> — positions where scouts met hostile creatures or
 *   failed to pass.</li>
 * </ul>
 */
public class ScoutIntel {

    public static final int MAX_SETTLEMENTS = 64;
    public static final int MAX_DANGERS = 48;

    public record ForeignSettlement(String factionId, String dim, int x, int y, int z, long seenAt) {
    }

    public record DangerArea(String dim, int x, int y, int z, String reason, long seenAt) {
    }

    private final Set<String> exploredChunks = new HashSet<>();
    private final List<ForeignSettlement> settlements = new ArrayList<>();
    private final List<DangerArea> dangers = new ArrayList<>();

    // --- exploration ---------------------------------------------------------

    /** Chunk key format: dim|x|z with chunk coordinates. */
    public static String chunkKey(String dim, int chunkX, int chunkZ) {
        return dim + "|" + chunkX + "|" + chunkZ;
    }

    public void markExplored(String dim, int chunkX, int chunkZ) {
        exploredChunks.add(chunkKey(dim, chunkX, chunkZ));
    }

    public boolean isExplored(String dim, int chunkX, int chunkZ) {
        return exploredChunks.contains(chunkKey(dim, chunkX, chunkZ));
    }

    public int exploredCount() {
        return exploredChunks.size();
    }

    public Set<String> exploredChunks() {
        return exploredChunks;
    }

    /**
     * Pure selection of the next scouting destination: nearest unexplored
     * chunk centre among candidates, skipping chunks near a known danger area
     * (danger radius in blocks). Returns the chunk coordinates or null.
     */
    @Nullable
    public static int[] nextTarget(List<int[]> candidateChunks, Set<String> explored,
                                   String dim, List<DangerArea> dangers,
                                   int fromChunkX, int fromChunkZ, int dangerRadiusChunks) {
        int[] best = null;
        long bestDist = Long.MAX_VALUE;
        for (int[] c : candidateChunks) {
            String key = chunkKey(dim, c[0], c[1]);
            if (explored.contains(key)) {
                continue;
            }
            if (nearDanger(dangers, dim, c[0], c[1], dangerRadiusChunks)) {
                continue;
            }
            long dx = c[0] - fromChunkX, dz = c[1] - fromChunkZ;
            long d = dx * dx + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    public static boolean nearDanger(List<DangerArea> dangers, String dim,
                                     int chunkX, int chunkZ, int radiusChunks) {
        for (DangerArea d : dangers) {
            if (!d.dim().equals(dim)) {
                continue;
            }
            long dx = (d.x() >> 4) - chunkX, dz = (d.z() >> 4) - chunkZ;
            if (dx * dx + dz * dz <= (long) radiusChunks * radiusChunks) {
                return true;
            }
        }
        return false;
    }

    // --- discoveries ----------------------------------------------------------

    public void noteSettlement(String factionId, String dim, int x, int y, int z, long seenAt) {
        settlements.removeIf(s -> s.factionId().equals(factionId)
                && s.dim().equals(dim) && Math.abs(s.x() - x) < 32 && Math.abs(s.z() - z) < 32);
        settlements.add(new ForeignSettlement(factionId, dim, x, y, z, seenAt));
        while (settlements.size() > MAX_SETTLEMENTS) {
            settlements.remove(0);
        }
    }

    public void noteDanger(String dim, int x, int y, int z, String reason, long seenAt) {
        dangers.removeIf(d -> d.dim().equals(dim)
                && (long) (d.x() - x) * (d.x() - x) + (long) (d.z() - z) * (d.z() - z) < 256);
        dangers.add(new DangerArea(dim, x, y, z, reason, seenAt));
        while (dangers.size() > MAX_DANGERS) {
            dangers.remove(0);
        }
    }

    public List<ForeignSettlement> settlements() {
        return settlements;
    }

    public List<DangerArea> dangers() {
        return dangers;
    }

    // --- persistence ----------------------------------------------------------

    /** Replaces all contents (used on world load). */
    public void copyFrom(ScoutIntel other) {
        exploredChunks.clear();
        exploredChunks.addAll(other.exploredChunks);
        settlements.clear();
        settlements.addAll(other.settlements);
        dangers.clear();
        dangers.addAll(other.dangers);
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        StringBuilder chunks = new StringBuilder();
        for (String c : exploredChunks) {
            if (chunks.length() > 0) {
                chunks.append(';');
            }
            chunks.append(c);
        }
        tag.putString("chunks", chunks.toString());
        ListTag st = new ListTag();
        for (ForeignSettlement s : settlements) {
            CompoundTag t = new CompoundTag();
            t.putString("faction", s.factionId());
            t.putString("dim", s.dim());
            t.putInt("x", s.x());
            t.putInt("y", s.y());
            t.putInt("z", s.z());
            t.putLong("at", s.seenAt());
            st.add(t);
        }
        tag.put("settlements", st);
        ListTag dg = new ListTag();
        for (DangerArea d : dangers) {
            CompoundTag t = new CompoundTag();
            t.putString("dim", d.dim());
            t.putInt("x", d.x());
            t.putInt("y", d.y());
            t.putInt("z", d.z());
            t.putString("why", d.reason());
            t.putLong("at", d.seenAt());
            dg.add(t);
        }
        tag.put("dangers", dg);
        return tag;
    }

    public static ScoutIntel load(CompoundTag tag, HolderLookup.Provider registries) {
        ScoutIntel intel = new ScoutIntel();
        for (String c : tag.getString("chunks").split(";")) {
            if (!c.isBlank()) {
                intel.exploredChunks.add(c);
            }
        }
        if (tag.contains("settlements")) {
            for (Tag t : tag.getList("settlements", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                intel.settlements.add(new ForeignSettlement(c.getString("faction"),
                        c.getString("dim"), c.getInt("x"), c.getInt("y"), c.getInt("z"),
                        c.getLong("at")));
            }
        }
        if (tag.contains("dangers")) {
            for (Tag t : tag.getList("dangers", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                intel.dangers.add(new DangerArea(c.getString("dim"), c.getInt("x"),
                        c.getInt("y"), c.getInt("z"), c.getString("why"), c.getLong("at")));
            }
        }
        return intel;
    }
}
