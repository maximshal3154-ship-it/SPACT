package dev.factions.war.build;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Council construction policy (spec 12.2, 15.2): decides what the faction
 * should build next from plain numbers, so it is unit-testable without a
 * world. AutoBuildPlanner supplies real values from saved sites, diplomacy
 * and actual storage contents. A proposal only survives when faction
 * storages already hold a share of the blueprint cost — the plan itself is
 * still executed by builders physically placing stored blocks (spec 11.2).
 */
public final class BuildNeedPolicy {

    /** Housing demand: one house per two members, plus one starter house. */
    public static final int SHOP_MIN_MEMBERS = 4;
    public static final int FORT_PEACE_MIN_MEMBERS = 10;
    public static final int SECOND_SHOP_MIN_MEMBERS = 12;
    /** Storage must cover at least 25% of the material cost (no empty plans). */
    private static final int COVERAGE_DENOM = 4;

    /**
     * @param memberCount   living faction members
     * @param foodStock     edible items physically present in storages
     * @param hasTownhall   townhall done or under construction
     * @param hasCastle     castle done or under construction
     * @param houseCount    houses done or under construction
     * @param shopCount     shops done or under construction
     * @param barracksCount barracks done or under construction
     * @param fortCount     forts done or under construction
     * @param hasWall       fortress wall done or under construction
     * @param atWar         the faction is currently at war
     * @param wallMinMembers population required before the council walls the settlement in peace
     * @param storageItems  aggregated storage contents (itemId -> count)
     * @param kindCosts     blueprint material costs per candidate kind
     */
    public record Input(
            int memberCount,
            int foodStock,
            boolean hasTownhall,
            boolean hasCastle,
            int houseCount,
            int shopCount,
            int barracksCount,
            int fortCount,
            boolean hasWall,
            boolean atWar,
            int wallMinMembers,
            Map<String, Integer> storageItems,
            Map<String, Map<String, Integer>> kindCosts) {

        public Input {
            if (storageItems == null) {
                storageItems = Map.of();
            }
            if (kindCosts == null) {
                kindCosts = Map.of();
            }
        }
    }

    private BuildNeedPolicy() {
    }

    /** First desired kind whose materials are actually available, or null. */
    @Nullable
    public static String nextProject(Input in) {
        for (String kind : desiredOrder(in)) {
            Map<String, Integer> costs = in.kindCosts().get(kind);
            if (costs == null || materialsAvailable(in.storageItems(), costs)) {
                return kind;
            }
        }
        return null;
    }

    /**
     * Council priorities, most urgent first (spec 15.2): seat of power,
     * hunger relief, housing for growth, market, walls, wartime defenses,
     * peacetime stronghold and trade expansion.
     */
    public static List<String> desiredOrder(Input in) {
        List<String> order = new ArrayList<>();
        if (!in.hasTownhall()) {
            order.add(Blueprints.TOWNHALL);
        }
        if (in.hasTownhall() && !in.hasCastle()) {
            order.add(Blueprints.CASTLE);
        }
        if (in.foodStock() <= 0 && in.shopCount() == 0
                && in.memberCount() >= SHOP_MIN_MEMBERS) {
            order.add(StyledBlueprints.SHOP);
        }
        int housingDemand = in.memberCount() / 2 + 1;
        if (in.houseCount() < housingDemand) {
            order.add(StyledBlueprints.HOUSE);
        }
        if (in.shopCount() == 0 && in.memberCount() >= SHOP_MIN_MEMBERS) {
            order.add(StyledBlueprints.SHOP);
        }
        if (!in.hasWall() && (in.atWar() || in.memberCount() >= in.wallMinMembers())) {
            order.add(StyledBlueprints.WALL);
        }
        if (in.atWar()) {
            if (in.barracksCount() == 0) {
                order.add(StyledBlueprints.BARRACKS);
            }
            if (in.fortCount() == 0) {
                order.add(StyledBlueprints.FORT);
            }
        }
        if (!in.atWar() && in.memberCount() >= FORT_PEACE_MIN_MEMBERS
                && in.fortCount() == 0) {
            order.add(StyledBlueprints.FORT);
        }
        if (in.memberCount() >= SECOND_SHOP_MIN_MEMBERS && in.shopCount() < 2) {
            order.add(StyledBlueprints.SHOP);
        }
        return order;
    }

    /**
     * Every required material must be present in storage at all, and the
     * covered share of the total cost must reach 25% — builders then fetch
     * blocks as they build, and a site that runs dry simply waits.
     */
    public static boolean materialsAvailable(Map<String, Integer> storage,
                                             Map<String, Integer> costs) {
        int totalNeeded = 0;
        int totalCovered = 0;
        for (Map.Entry<String, Integer> e : costs.entrySet()) {
            int have = storage.getOrDefault(e.getKey(), 0);
            if (have <= 0) {
                return false;
            }
            totalNeeded += e.getValue();
            totalCovered += Math.min(have, e.getValue());
        }
        return totalNeeded == 0 || totalCovered * COVERAGE_DENOM >= totalNeeded;
    }
}
