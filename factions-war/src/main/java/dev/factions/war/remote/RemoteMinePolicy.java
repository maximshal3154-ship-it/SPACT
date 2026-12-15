package dev.factions.war.remote;

/**
 * Pure policy for abstract remote mining (spec 7.3): a remote pass mines only
 * what is allowed by real miners on staff, the per-pass cap, known deposits
 * and the tracked pickaxe budget. Never creates resources by itself — it only
 * bounds how many known ore positions may be claimed for deferred delivery.
 */
public final class RemoteMinePolicy {

    private RemoteMinePolicy() {
    }

    public static int blocksThisPass(int miners, int capPerPass,
                                     int knownDeposits, int toolBudgetBlocks) {
        return Math.max(0, Math.min(Math.min(miners, capPerPass),
                Math.min(knownDeposits, toolBudgetBlocks)));
    }

    /**
     * Whole pickaxes used up by accumulated wear (they are removed from real
     * storages on reconciliation); never more than owned.
     */
    public static int toolsUsedUp(int wear, int usesPerTool, int pickaxes) {
        if (usesPerTool <= 0 || pickaxes <= 0) {
            return 0;
        }
        return Math.min(wear / usesPerTool, pickaxes);
    }
}
