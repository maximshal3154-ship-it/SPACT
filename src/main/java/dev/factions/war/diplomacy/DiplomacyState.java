package dev.factions.war.diplomacy;

/**
 * Diplomatic state between two factions, derived from the relation value in [-100, +100].
 * Thresholds are intentionally simple and data-overridable in later stages.
 */
public enum DiplomacyState {
    WAR(-100, -60),
    HOSTILE(-59, -30),
    TENSION(-29, -10),
    NEUTRAL(-9, 9),
    PEACE(10, 39),
    FRIENDSHIP(40, 69),
    ALLIANCE(70, 100);

    private final int minInclusive;
    private final int maxInclusive;

    DiplomacyState(int minInclusive, int maxInclusive) {
        this.minInclusive = minInclusive;
        this.maxInclusive = maxInclusive;
    }

    public static DiplomacyState of(int relation) {
        int v = clamp(relation);
        for (DiplomacyState s : values()) {
            if (v >= s.minInclusive && v <= s.maxInclusive) {
                return s;
            }
        }
        return NEUTRAL;
    }

    public static int clamp(int relation) {
        return Math.max(-100, Math.min(100, relation));
    }

    public boolean isAtWar() {
        return this == WAR;
    }

    public boolean isFriendly() {
        return this == FRIENDSHIP || this == ALLIANCE;
    }

    public int minInclusive() {
        return minInclusive;
    }

    public int maxInclusive() {
        return maxInclusive;
    }
}
