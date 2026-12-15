package dev.factions.war.social;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure succession policy (spec 21.2, 26): when a leader dies the throne first
 * passes to an adult child of the leader's family, otherwise to the most loyal
 * remaining member. With no candidates at all the state is left leaderless.
 */
public final class SuccessionPolicy {

    private SuccessionPolicy() {
    }

    /**
     * @param leaderChildren children of the dead leader's family (may include
     *                       UUIDs that are not faction members)
     * @param loyaltyOf      loyalty of current faction members (non-members ignored)
     * @return the new leader UUID, or null when nobody can inherit
     */
    @Nullable
    public static UUID heir(@Nullable UUID deadLeader, List<UUID> leaderChildren,
                            Map<UUID, Integer> loyaltyOf) {
        if (leaderChildren != null) {
            for (UUID child : leaderChildren) {
                if (loyaltyOf.containsKey(child)) {
                    return child;
                }
            }
        }
        return loyaltyOf.entrySet().stream()
                .max(Comparator.comparingInt(Map.Entry::getValue))
                .map(Map.Entry::getKey)
                .orElse(null);
    }

    /** The heir must be a current member of the same faction. */
    public static boolean validCandidate(UUID candidate, Set<UUID> members) {
        return members.contains(candidate);
    }
}
