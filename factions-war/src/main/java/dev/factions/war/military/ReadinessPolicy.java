package dev.factions.war.military;

import java.util.Map;

/**
 * Pure readiness assessment (stage 20.3, spec 16). A civilization's readiness
 * level is computed from real capabilities — never from member count alone.
 *
 * <p>Inputs are real-world facts: food per member, weapons in storage, the
 * mobilized roster size, average loyalty, scouted knowledge, and defensive
 * structures (walls/forts). Each capability contributes a capped share, so a
 * horde of unarmed, starving NPCs can never reach HIGH readiness.</p>
 */
public final class ReadinessPolicy {

    public enum Level { LOW, MEDIUM, HIGH }

    private ReadinessPolicy() {
    }

    public record Result(int score, Level level, String weakest) {
    }

    /**
     * @param foodPerMember   food items divided by member count
     * @param weapons         melee/ranged weapons actually in faction storage
     * @param militiaSize     mobilized members right now
     * @param memberCount     total members
     * @param avgLoyalty      0..100 average member loyalty
     * @param exploredChunks  scouted chunk count (intel)
     * @param defenses        walls + forts completed
     */
    public static Result assess(float foodPerMember, int weapons, int militiaSize,
                                int memberCount, int avgLoyalty, int exploredChunks,
                                int defenses) {
        // Food: full share at >= 3 food per member.
        float food = Math.min(1f, foodPerMember / 3f);
        // Weapons: full share at >= half the members armed.
        float armed = Math.min(1f, memberCount == 0 ? 0f : weapons / (0.5f * memberCount));
        // Mobilization: full share at >= 25% mobilized.
        float mobilized = Math.min(1f, memberCount == 0 ? 0f : militiaSize / (0.25f * memberCount));
        // Loyalty: full share at >= 75.
        float morale = Math.min(1f, Math.max(0f, avgLoyalty) / 75f);
        // Intel: full share at 64 explored chunks.
        float intel = Math.min(1f, exploredChunks / 64f);
        // Defense: full share at >= 1 defense structure.
        float defense = Math.min(1f, defenses);

        float score = 100f * (food * 0.25f + armed * 0.25f + mobilized * 0.1f
                + morale * 0.15f + intel * 0.15f + defense * 0.1f);
        score = Math.max(0f, Math.min(100f, score));

        String weakest = weakestOf(food, armed, mobilized, morale, intel, defense);
        Level level = score >= 66f ? Level.HIGH : score >= 33f ? Level.MEDIUM : Level.LOW;
        return new Result(Math.round(score), level, weakest);
    }

    private static String weakestOf(float food, float armed, float mobilized,
                                    float morale, float intel, float defense) {
        float min = food;
        String name = "supplies";
        if (armed < min) {
            min = armed;
            name = "weapons";
        }
        if (mobilized < min) {
            min = mobilized;
            name = "mobilization";
        }
        if (morale < min) {
            min = morale;
            name = "loyalty";
        }
        if (intel < min) {
            min = intel;
            name = "intel";
        }
        if (defense < min) {
            name = "defenses";
        }
        return name;
    }
}
