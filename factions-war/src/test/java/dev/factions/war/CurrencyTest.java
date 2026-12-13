package dev.factions.war;

import dev.factions.war.economy.Currency;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrencyTest {

    @Test
    void vanillaCraftingRatiosHold() {
        assertEquals(9, Currency.GOLD_INGOT.baseValue());
        assertEquals(81, Currency.GOLD_BLOCK.baseValue());
        assertEquals(9 * Currency.GOLD_INGOT.baseValue(), Currency.GOLD_BLOCK.baseValue());
        assertEquals(9, Currency.IRON_INGOT.baseValue());
        assertEquals(81, Currency.IRON_BLOCK.baseValue());
        assertEquals(9 * Currency.IRON_INGOT.baseValue(), Currency.IRON_BLOCK.baseValue());
        assertEquals(1, Currency.GOLD_NUGGET.baseValue());
        assertEquals(1, Currency.IRON_NUGGET.baseValue());
    }

    @Test
    void allSevenVanillaItems() {
        assertEquals(7, Currency.values().length);
        for (Currency c : Currency.values()) {
            assertTrue(c.itemId().startsWith("minecraft:"),
                    "Currency must reference a vanilla item: " + c.itemId());
        }
    }

    @Test
    void lookup() {
        assertEquals(Optional.of(Currency.DIAMOND), Currency.byItemId("minecraft:diamond"));
        assertEquals(Optional.empty(), Currency.byItemId("minecraft:dirt"));
    }

    @Test
    void multiplier() {
        assertEquals(81, Currency.GOLD_BLOCK.valueWithMultiplier(1.0));
        assertEquals(162, Currency.GOLD_BLOCK.valueWithMultiplier(2.0));
        assertEquals(0, Currency.GOLD_BLOCK.valueWithMultiplier(-5.0));
        assertEquals(729, Currency.DIAMOND.valueWithMultiplier(Currency.defaultDiamondMultiplier()));
    }
}
