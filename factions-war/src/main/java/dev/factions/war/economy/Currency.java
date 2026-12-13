package dev.factions.war.economy;

import java.util.Optional;

/**
 * The seven vanilla currency items allowed by the project rules (spec 8.1).
 * Values are expressed in "minor unit" terms that mirror vanilla crafting ratios:
 * nugget = 1, ingot = 9 nuggets, block = 9 ingots = 81 nuggets.
 * Iron and gold are separate metal scales; diamonds are a separate asset whose
 * value is market-driven and therefore configurable, never hard-coded as an
 * immutable exchange rate (spec 8.2).
 *
 * Item ids are kept as strings so this enum stays testable without a registry.
 */
public enum Currency {
    GOLD_NUGGET("minecraft:gold_nugget", MetalScale.GOLD, 1),
    GOLD_INGOT("minecraft:gold_ingot", MetalScale.GOLD, 9),
    GOLD_BLOCK("minecraft:gold_block", MetalScale.GOLD, 81),
    IRON_NUGGET("minecraft:iron_nugget", MetalScale.IRON, 1),
    IRON_INGOT("minecraft:iron_ingot", MetalScale.IRON, 9),
    IRON_BLOCK("minecraft:iron_block", MetalScale.IRON, 81),
    DIAMOND("minecraft:diamond", MetalScale.DIAMOND, 729);

    public enum MetalScale { GOLD, IRON, DIAMOND }

    private final String itemId;
    private final MetalScale scale;
    private final int baseValue;

    Currency(String itemId, MetalScale scale, int baseValue) {
        this.itemId = itemId;
        this.scale = scale;
        this.baseValue = baseValue;
    }

    public String itemId() {
        return itemId;
    }

    public MetalScale scale() {
        return scale;
    }

    /**
     * Base value in minor units of the same metal scale. Cross-scale conversion
     * must go through market pricing, never through this value.
     */
    public int baseValue() {
        return baseValue;
    }

    /** Value of this denomination under a given market multiplier (>= 0). */
    public int valueWithMultiplier(double multiplier) {
        return (int) Math.round(baseValue * Math.max(0.0, multiplier));
    }

    /** Default market multiplier applied to diamonds; configurable per world later. */
    public static double defaultDiamondMultiplier() {
        return 1.0;
    }

    public static Optional<Currency> byItemId(String itemId) {
        for (Currency c : values()) {
            if (c.itemId.equals(itemId)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }
}
