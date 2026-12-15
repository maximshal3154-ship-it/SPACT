package dev.factions.war.social;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure unrest policy (spec 25): average loyalty becomes unrest; a faction
 * revolts only after several consecutive passes below the threshold and with
 * enough members to split into two viable groups. Seceders are the least
 * loyal members, leaving at least {@code minKeep} members behind.
 */
public final class UnrestPolicy {

    /** Consecutive low-loyalty passes required before a revolt triggers. */
    public static final int PASSES_TO_REVOLT = 3;

    private UnrestPolicy() {
    }

    /** Unrest percent: 100 - average loyalty, clamped to 0..100. */
    public static int unrest(List<Integer> loyalties) {
        if (loyalties == null || loyalties.isEmpty()) {
            return 0;
        }
        long sum = 0;
        for (int l : loyalties) {
            sum += l;
        }
        return Math.max(0, Math.min(100, 100 - (int) (sum / loyalties.size())));
    }

    public static boolean revoltWanted(int avgLoyalty, int passesBelowThreshold,
                                       int threshold, int minMembers, int memberCount) {
        if (memberCount < minMembers + 2) {
            return false;
        }
        return avgLoyalty < threshold && passesBelowThreshold >= PASSES_TO_REVOLT;
    }

    /**
     * Least loyal members that split away: everyone below {@code threshold},
     * but the old faction keeps at least {@code minKeep} members and at least
     * one member actually secedes. Returns null when a split is not viable.
     */
    @Nullable
    public static List<UUID> pickSeceders(Map<UUID, Integer> loyaltyByMember,
                                          int threshold, int minKeep) {
        List<Map.Entry<UUID, Integer>> sorted = new ArrayList<>(loyaltyByMember.entrySet());
        sorted.sort((a, b) -> Integer.compare(a.getValue(), b.getValue()));
        List<UUID> seceders = new ArrayList<>();
        for (Map.Entry<UUID, Integer> e : sorted) {
            if (loyaltyByMember.size() - seceders.size() <= minKeep) {
                break;
            }
            if (e.getValue() < threshold) {
                seceders.add(e.getKey());
            }
        }
        return seceders.isEmpty() ? null : seceders;
    }
}
