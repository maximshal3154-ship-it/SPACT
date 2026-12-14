package dev.factions.war.family;

import java.util.List;
import java.util.UUID;

/**
 * Pure family rules (spec 22): who may pair, how many children a family plans,
 * when a birth is allowed. Tested without a Minecraft server.
 */
public final class FamilyPolicy {

    private FamilyPolicy() {
    }

    /** Two members may form a pair when both are unpaired and distinct. */
    public static boolean canPair(UUID a, UUID b, boolean aPaired, boolean bPaired) {
        return a != null && b != null && !a.equals(b) && !aPaired && !bPaired;
    }

    /** Planned children per family: 1..maxChildren, given a roll in [0, max). */
    public static int targetChildren(int maxChildren, int roll) {
        int max = Math.max(1, Math.min(8, maxChildren));
        int r = Math.floorMod(roll, max);
        return 1 + r;
    }

    /** A family may grow only below its planned number of children. */
    public static boolean canHaveChild(Family family) {
        return family != null && family.hasRoomForChild();
    }

    /** True when every member of the list is distinct. */
    public static boolean allDistinct(List<UUID> members) {
        return members == null || members.size() == members.stream().distinct().count();
    }
}
