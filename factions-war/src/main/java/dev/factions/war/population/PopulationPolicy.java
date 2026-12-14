package dev.factions.war.population;

import java.util.Map;

/**
 * Pure growth decision model (spec 16 social sim, population part). A faction
 * grows only when it has at least a breeding pair, free room below the cap,
 * a passed chance gate and enough physically stored food to pay the cost.
 */
public final class PopulationPolicy {

    private PopulationPolicy() {
    }

    /**
     * @param npcMembers    current NPC member count (players excluded)
     * @param foodCount     food items physically present in faction storages
     * @param foodCost      food items consumed per newborn
     * @param cap           hard cap of NPC members per faction
     * @param maxBirths     max newborns per pass
     * @param freeHousing   free vanilla beds available for newborns
     * @param chancePassed  pre-rolled gate (interval randomness lives at the caller)
     * @return number of newborns this pass
     */
    public static int births(int npcMembers, int foodCount, int foodCost,
                             int cap, int maxBirths, int freeHousing, boolean chancePassed) {
        if (npcMembers < 2) {
            return 0;
        }
        if (!chancePassed) {
            return 0;
        }
        if (foodCost <= 0) {
            return 0;
        }
        int room = cap - npcMembers;
        if (room <= 0) {
            return 0;
        }
        if (freeHousing <= 0) {
            return 0;
        }
        int affordable = foodCount / foodCost;
        return Math.min(Math.min(Math.min(room, affordable), freeHousing),
                Math.max(0, maxBirths));
    }

    /**
     * Weighted pick from the faction preset's vanilla mob ids ({@code minecraft:*}).
     * {@code roll01} is a pre-rolled uniform value in [0, 1). Returns null when
     * weights are empty or the roll is out of range; callers must never invent
     * a species.
     */
    public static String pickWeighted(Map<String, Integer> weights, double roll01) {
        if (weights == null || weights.isEmpty()) {
            return null;
        }
        long total = 0;
        for (Integer w : weights.values()) {
            if (w != null && w > 0) {
                total += w;
            }
        }
        if (total <= 0) {
            return null;
        }
        long roll = (long) (roll01 * total);
        for (Map.Entry<String, Integer> e : weights.entrySet()) {
            int w = e.getValue() == null ? 0 : e.getValue();
            if (w <= 0) {
                continue;
            }
            roll -= w;
            if (roll < 0) {
                return e.getKey();
            }
        }
        return null;
    }
}
