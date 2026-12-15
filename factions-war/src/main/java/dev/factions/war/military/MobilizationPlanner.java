package dev.factions.war.military;

import javax.annotation.Nullable;

/**
 * Pure mobilization math (spec 17.1, 18): which combat class the available
 * real weapons support, how many members a percent target means, and who may
 * be drafted. No world or registry access, so every rule stays unit-testable.
 */
public final class MobilizationPlanner {

    public static final int ARROWS_PER_ARCHER = 16;

    private MobilizationPlanner() {
    }

    /** First fitting class for the available real weapons (spec 18.2). */
    @Nullable
    public static Plan plan(boolean sword, boolean bow, boolean arrows) {
        if (sword) {
            return new Plan("soldier", 0);
        }
        if (bow && arrows) {
            return new Plan("archer", ARROWS_PER_ARCHER);
        }
        return null;
    }

    /** At least one fighter even in a tiny faction; zero for an empty one. */
    public static int targetSize(int members, int percent) {
        if (members <= 0 || percent <= 0) {
            return 0;
        }
        return Math.max(1, members * percent / 100);
    }

    /** Babies, the leader and active caravan carriers stay out of the draft. */
    public static boolean eligible(boolean baby, boolean leader, boolean activeCarrier) {
        return !baby && !leader && !activeCarrier;
    }

    /** klass is a JobType id; arrows is the real arrow count an archer takes. */
    public record Plan(String klass, int arrows) {
    }
}
