package dev.factions.war.military;

/**
 * Pure battle math (spec 19.3): morale from headcounts and casualties, and
 * the retreat decision. No world or registry access, so every rule stays
 * unit-testable.
 */
public final class BattlePolicy {

    private BattlePolicy() {
    }

    /**
     * Morale 0..100: own casualties drain it fast, enemy casualties and local
     * numerical superiority lift it (spec 19.3).
     */
    public static int morale(int ourAlive, int theirAlive,
                             int ourCasualties, int theirCasualties) {
        int morale = 100 - ourCasualties * 20 + theirCasualties * 10;
        if (theirAlive > ourAlive) {
            morale -= Math.min(40, (theirAlive - ourAlive) * 10);
        }
        if (ourAlive > theirAlive) {
            morale += Math.min(20, (ourAlive - theirAlive) * 5);
        }
        return Math.max(0, Math.min(100, morale));
    }

    /** Below the threshold the side disengages and runs home (spec 19.3). */
    public static boolean retreatWanted(int morale, int threshold) {
        return morale < threshold;
    }
}
