package dev.factions.war.ai;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Individual NPC memory and light experience-based learning (stage 20.2).
 *
 * <p>Three bounded, persisted knowledge stores per NPC:</p>
 * <ul>
 *   <li><b>Deposit scores</b> — exponential moving average of work outcome per
 *   known resource position (ore vein, tree cluster). A miner that repeatedly
 *   gets stuck near a deposit learns to avoid it; rich, reachable deposits gain
 *   score and get preferred even when farther away. This genuinely changes
 *   target selection, not just a displayed number.</li>
 *   <li><b>Danger spots</b> — positions where the NPC failed (stuck, abandoned
 *   target). Targets within {@link #DANGER_RADIUS} of a danger spot are
 *   skipped for a while.</li>
 *   <li><b>Work episodes</b> — one record per completed work episode (delivery),
 *   with a bounded internal reward. Drives per-job success rate and average
 *   reward, which the civilization brain aggregates (never deletes individual
 *   data).</li>
 * </ul>
 *
 * <p>Internal rewards are dimensionless learning signals: they are not game
 * currency and never create items. Learning updates happen once per completed
 * episode, never per tick. All stores are bounded so long-lived worlds stay
 * cheap; oldest entries are evicted first.</p>
 */
public class NpcMemory {

    public static final int MAX_EVENTS = 24;
    public static final int MAX_DEPOSIT_SCORES = 48;
    public static final int DANGER_RADIUS = 8;
    /** Learning rate of the deposit EMA. */
    public static final float ALPHA = 0.35f;
    /** Deposit score at or below which the spot counts as dangerous. */
    public static final float DANGER_THRESHOLD = -0.8f;

    public record Event(String kind, String dim, int x, int y, int z, long at) {
        public static final String KIND_SUCCESS = "success";
        public static final String KIND_STUCK = "stuck";
        public static final String KIND_DANGER = "danger";
        public static final String KIND_LOST_TOOL = "lost_tool";
    }

    /** Per-job aggregated learning outcome (one per finished episode). */
    public static class JobLearning {
        private int episodes;
        private int successes;
        private float totalReward;
        private float avgReward;

        public void record(boolean success, float reward) {
            episodes++;
            if (success) {
                successes++;
            }
            totalReward += reward;
            avgReward = totalReward / episodes;
        }

        public int episodes() {
            return episodes;
        }

        public int successes() {
            return successes;
        }

        public float avgReward() {
            return avgReward;
        }

        /** Success rate 0..1, or 0 when nothing was learned yet. */
        public float successRate() {
            return episodes == 0 ? 0f : (float) successes / episodes;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("episodes", episodes);
            tag.putInt("successes", successes);
            tag.putFloat("totalReward", totalReward);
            return tag;
        }

        public static JobLearning load(CompoundTag tag) {
            JobLearning l = new JobLearning();
            l.episodes = tag.getInt("episodes");
            l.successes = tag.getInt("successes");
            l.totalReward = tag.getFloat("totalReward");
            l.avgReward = l.episodes > 0 ? l.totalReward / l.episodes : 0f;
            return l;
        }
    }

    private final List<Event> events = new ArrayList<>();
    private final Map<String, Float> depositScores = new HashMap<>();
    private final Map<String, JobLearning> jobs = new HashMap<>();

    // --- events -------------------------------------------------------------

    public List<Event> events() {
        return events;
    }

    public void recordEvent(String kind, String dim, int x, int y, int z, long gameTime) {
        events.add(new Event(kind, dim, x, y, z, gameTime));
        while (events.size() > MAX_EVENTS) {
            events.remove(0);
        }
    }

    // --- deposit learning ---------------------------------------------------

    private static String key(String dim, int x, int y, int z) {
        return dim + "|" + x + "," + y + "," + z;
    }

    /**
     * Reinforces the outcome of working at a position. Positive reward for a
     * real successful break, negative for being stuck or abandoning.
     */
    public void recordDepositOutcome(String dim, int x, int y, int z, float reward) {
        String k = key(dim, x, y, z);
        float prev = depositScores.getOrDefault(k, 0f);
        float next = (1 - ALPHA) * prev + ALPHA * clamp(reward);
        depositScores.put(k, next);
        if (next <= DANGER_THRESHOLD) {
            recordEvent(Event.KIND_DANGER, dim, x, y, z, 0);
        }
        while (depositScores.size() > MAX_DEPOSIT_SCORES) {
            String oldest = depositScores.keySet().iterator().next();
            depositScores.remove(oldest);
        }
    }

    public float depositScore(String dim, int x, int y, int z) {
        return depositScores.getOrDefault(key(dim, x, y, z), 0f);
    }

    public Map<String, Float> depositScores() {
        return depositScores;
    }

    /** True when the position is within {@link #DANGER_RADIUS} of a learned danger spot. */
    public boolean isDangerous(String dim, int x, int y, int z) {
        for (Event e : events) {
            if (Event.KIND_DANGER.equals(e.kind()) && e.dim().equals(dim)
                    && distSqr(e.x(), e.y(), e.z(), x, y, z) <= (long) DANGER_RADIUS * DANGER_RADIUS) {
                return true;
            }
        }
        return false;
    }

    private static long distSqr(int x1, int y1, int z1, int x2, int y2, int z2) {
        long dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Pure ranking key for target choice: learned score outweighs moderate
     * distance, dangerous spots rank below everything usable. Higher is
     * better; a negative result means "avoid".
     */
    public static float rank(float learnedScore, double distSqr, boolean dangerous) {
        if (dangerous) {
            return Float.NEGATIVE_INFINITY;
        }
        return learnedScore * 64f - (float) Math.sqrt(Math.max(0, distSqr));
    }

    private static float clamp(float v) {
        return Math.max(-3f, Math.min(3f, v));
    }

    // --- episodes -----------------------------------------------------------

    /**
     * Records one finished work episode. Called once per delivery — the caller
     * must not re-reward the same episode (protection against double reward:
     * the session resets its episode state immediately after recording).
     */
    public JobLearning recordEpisode(String jobId, boolean success, float reward) {
        JobLearning l = jobs.computeIfAbsent(jobId, k -> new JobLearning());
        l.record(success, reward);
        return l;
    }

    @Nullable
    public JobLearning job(String jobId) {
        return jobs.get(jobId);
    }

    public Map<String, JobLearning> jobs() {
        return jobs;
    }

    /** Average success rate across all learned jobs, for civilization aggregation. */
    public float overallSuccessRate() {
        if (jobs.isEmpty()) {
            return 0f;
        }
        float sum = 0f;
        for (JobLearning l : jobs.values()) {
            sum += l.successRate();
        }
        return sum / jobs.size();
    }

    // --- persistence --------------------------------------------------------

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ListTag ev = new ListTag();
        for (Event e : events) {
            CompoundTag t = new CompoundTag();
            t.putString("kind", e.kind());
            t.putString("dim", e.dim());
            t.putInt("x", e.x());
            t.putInt("y", e.y());
            t.putInt("z", e.z());
            t.putLong("at", e.at());
            ev.add(t);
        }
        tag.put("events", ev);
        CompoundTag dep = new CompoundTag();
        depositScores.forEach(dep::putFloat);
        tag.put("deposits", dep);
        CompoundTag jb = new CompoundTag();
        jobs.forEach((k, v) -> jb.put(k, v.save()));
        tag.put("jobs", jb);
        return tag;
    }

    public static NpcMemory load(CompoundTag tag, HolderLookup.Provider registries) {
        NpcMemory m = new NpcMemory();
        if (tag.contains("events")) {
            ListTag ev = tag.getList("events", Tag.TAG_COMPOUND);
            for (int i = 0; i < ev.size() && i < MAX_EVENTS; i++) {
                CompoundTag t = ev.getCompound(i);
                m.events.add(new Event(t.getString("kind"), t.getString("dim"),
                        t.getInt("x"), t.getInt("y"), t.getInt("z"), t.getLong("at")));
            }
        }
        if (tag.contains("deposits")) {
            CompoundTag dep = tag.getCompound("deposits");
            for (String k : dep.getAllKeys()) {
                if (m.depositScores.size() >= MAX_DEPOSIT_SCORES) {
                    break;
                }
                m.depositScores.put(k, dep.getFloat(k));
            }
        }
        if (tag.contains("jobs")) {
            CompoundTag jb = tag.getCompound("jobs");
            for (String k : jb.getAllKeys()) {
                m.jobs.put(k, JobLearning.load(jb.getCompound(k)));
            }
        }
        return m;
    }
}
