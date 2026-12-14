package dev.factions.war;

import dev.factions.war.economy.PriceModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Non-uniform pricing (spec 9): different goods have different base prices and
 * scarcity raises the price above the base.
 */
public class PriceModelTest {

    @Test
    void goodsHaveDifferentBasePrices() {
        assertTrue(PriceModel.basePrice("minecraft:golden_carrot")
                > PriceModel.basePrice("minecraft:bread"));
        assertTrue(PriceModel.basePrice("minecraft:bread")
                > PriceModel.basePrice("minecraft:wheat"));
        assertTrue(PriceModel.basePrice("minecraft:pumpkin_pie")
                > PriceModel.basePrice("minecraft:carrot"));
    }

    @Test
    void richStockCostsBasePrice() {
        assertEquals(2, PriceModel.price("minecraft:bread", 8, 8, 1));
        assertEquals(2, PriceModel.price("minecraft:bread", 50, 8, 1));
    }

    @Test
    void scarcityRaisesPrice() {
        int stock = 5;
        int target = 8;
        assertEquals(5, PriceModel.price("minecraft:bread", stock, target, 1));
        assertEquals(8, PriceModel.price("minecraft:bread", stock, target, 2));
        assertEquals(4, PriceModel.price("minecraft:wheat", stock, target, 1));
        assertEquals(11, PriceModel.price("minecraft:golden_carrot", stock, target, 1));
    }

    @Test
    void zeroStockIsMostExpensive() {
        int p = PriceModel.price("minecraft:bread", 0, 8, 1);
        assertEquals(10, p);
        assertTrue(p > PriceModel.price("minecraft:bread", 5, 8, 1));
    }

    @Test
    void unknownFoodStillHasFallbackPrice() {
        assertEquals(1, PriceModel.basePrice("minecraft:unknown_food"));
    }

    @Test
    void zeroScarcityStepDisablesSurcharge() {
        assertEquals(2, PriceModel.price("minecraft:bread", 0, 8, 0));
    }

    @Test
    void surchargeIsCapped() {
        int p = PriceModel.price("minecraft:bread", 0, 100000, 64);
        assertTrue(p < 4200);
    }
}
