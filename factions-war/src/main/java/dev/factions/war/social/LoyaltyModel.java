package dev.factions.war.social;

/**
 * Pure loyalty model (spec 22, 25): how one social pass changes a member's
 * loyalty based on real faction conditions. No world access, fully unit
 * testable. Deltas are applied once per social pass, then the result is
 * clamped to 0..100.
 */
public final class LoyaltyModel {

    /** Loyalty every new member starts with. */
    public static final int START = 70;

    /** Tax rate above which members grow resentful (spec 25). */
    public static final int TAX_COMFORT_LIMIT = 15;

    private LoyaltyModel() {
    }

    public static int update(int loyalty, boolean wellFed, int taxPercent,
                             boolean atWar, boolean recentDefeat, boolean recentVictory,
                             boolean unassigned) {
        int v = loyalty;
        v += wellFed ? 1 : -2;
        if (taxPercent > TAX_COMFORT_LIMIT) {
            v -= (taxPercent - TAX_COMFORT_LIMIT) / 5;
        }
        if (atWar) {
            v -= 1;
        }
        if (recentDefeat) {
            v -= 5;
        }
        if (recentVictory) {
            v += 3;
        }
        if (unassigned) {
            v -= 2;
        }
        return clamp(v);
    }

    public static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
