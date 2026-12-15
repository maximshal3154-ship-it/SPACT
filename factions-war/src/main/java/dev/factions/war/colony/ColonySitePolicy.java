package dev.factions.war.colony;

/**
 * Pure council rules for founding colonies (spec 14.1, user request): a
 * growing civilization may hold only a few outposts, and the kind chosen
 * reflects what the faction actually lacks — food, ore, or production.
 */
public final class ColonySitePolicy {

    public static final int MIN_COLONISTS = 8;

    private ColonySitePolicy() {
    }

    public static boolean canFound(int memberCount, int currentColonies, int maxColonies) {
        return memberCount >= MIN_COLONISTS && currentColonies < maxColonies;
    }

    /**
     * @param foodStock    edible items in storage
     * @param mineralStock ore/ingot/wood-like building stock
     * @param shopCount    completed markets or shops
     */
    public static ColonyType pickType(int foodStock, int mineralStock, int shopCount,
                                      int memberCount) {
        if (foodStock < memberCount) {
            return ColonyType.AGRICULTURAL;
        }
        if (mineralStock < memberCount * 2) {
            return ColonyType.MINING;
        }
        if (shopCount == 0) {
            return ColonyType.UNIVERSAL;
        }
        return ColonyType.PRODUCTION;
    }
}
