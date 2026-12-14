package dev.factions.war.economy;

import java.util.Map;

/**
 * Non-uniform prices (spec 9): every good has its own base price in currency
 * items, and scarcity raises the price above the base. Pure logic, tested.
 */
public final class PriceModel {

    /** Base prices in wage-currency units (vanilla items only). */
    private static final Map<String, Integer> BASE_PRICES = Map.ofEntries(
            Map.entry("minecraft:wheat", 1),
            Map.entry("minecraft:carrot", 1),
            Map.entry("minecraft:potato", 1),
            Map.entry("minecraft:sweet_berries", 1),
            Map.entry("minecraft:beetroot", 1),
            Map.entry("minecraft:bread", 2),
            Map.entry("minecraft:baked_potato", 2),
            Map.entry("minecraft:apple", 2),
            Map.entry("minecraft:porkchop", 2),
            Map.entry("minecraft:beef", 2),
            Map.entry("minecraft:chicken", 2),
            Map.entry("minecraft:mutton", 2),
            Map.entry("minecraft:rabbit", 2),
            Map.entry("minecraft:cod", 2),
            Map.entry("minecraft:salmon", 2),
            Map.entry("minecraft:cooked_cod", 2),
            Map.entry("minecraft:cooked_porkchop", 3),
            Map.entry("minecraft:cooked_beef", 3),
            Map.entry("minecraft:cooked_chicken", 3),
            Map.entry("minecraft:cooked_mutton", 3),
            Map.entry("minecraft:cooked_salmon", 3),
            Map.entry("minecraft:pumpkin_pie", 4),
            Map.entry("minecraft:golden_carrot", 8));

    private PriceModel() {
    }

    public static int basePrice(String itemId) {
        return BASE_PRICES.getOrDefault(itemId, 1);
    }

    public static boolean isKnown(String itemId) {
        return BASE_PRICES.containsKey(itemId);
    }

    /**
     * Current price of one item: base price plus a scarcity surcharge while
     * stock is below the target level. Richly stocked goods cost the base.
     *
     * @param itemId        vanilla item id
     * @param stock         current physical stock in the market
     * @param targetStock   stock level considered comfortable
     * @param scarcityStep  currency items added per missing unit below target
     */
    public static int price(String itemId, int stock, int targetStock, int scarcityStep) {
        int base = basePrice(itemId);
        if (scarcityStep <= 0 || targetStock <= 0 || stock >= targetStock) {
            return base;
        }
        long surcharge = (long) (targetStock - stock) * scarcityStep;
        return base + (int) Math.min(surcharge, 4096);
    }
}
