package dev.factions.war;

import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.trade.CaravanPlanner;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaravanPlannerTest {

    private static Map<String, Integer> counts(Object... pairs) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    @Test
    void picksSurplusToDeficitTrade() {
        Map<String, Integer> from = counts(
                "minecraft:wheat", 200, "minecraft:oak_log", 20, "minecraft:carrot", 10);
        Map<String, Integer> to = counts(
                "minecraft:wheat", 10, "minecraft:oak_log", 300);
        CaravanPlanner.Plan plan = CaravanPlanner.plan(from, to,
                0, 100000, 64, 96, 1);
        assertEquals("minecraft:wheat", plan.item());
        assertEquals(64, plan.count());
        assertTrue(plan.pricePerUnit() > 1);
        assertEquals(64 * plan.pricePerUnit(), plan.totalValue());
    }

    @Test
    void noTradeWithoutSurplusOrDeficit() {
        Map<String, Integer> from = counts("minecraft:wheat", 50);
        Map<String, Integer> to = counts("minecraft:wheat", 50);
        assertNull(CaravanPlanner.plan(from, to, 0, 100000, 64, 96, 1));
        Map<String, Integer> richFrom = counts("minecraft:wheat", 500);
        Map<String, Integer> richTo = counts("minecraft:wheat", 500);
        assertNull(CaravanPlanner.plan(richFrom, richTo, 0, 100000, 64, 96, 1));
    }

    @Test
    void refusesWarAndHostilePartners() {
        Map<String, Integer> from = counts("minecraft:wheat", 500);
        Map<String, Integer> to = counts("minecraft:wheat", 10);
        assertNull(CaravanPlanner.plan(from, to, -100, 100000, 64, 96, 1));
        assertNull(CaravanPlanner.plan(from, to, -59, 100000, 64, 96, 1));
        assertEquals(DiplomacyState.WAR, DiplomacyState.of(-100));
    }

    @Test
    void respectsDestinationFinances() {
        Map<String, Integer> from = counts("minecraft:wheat", 500);
        Map<String, Integer> to = counts("minecraft:wheat", 10);
        CaravanPlanner.Plan full = CaravanPlanner.plan(from, to,
                0, 100000, 64, 96, 5);
        CaravanPlanner.Plan poor = CaravanPlanner.plan(from, to,
                0, full.pricePerUnit() * 10, 64, 96, 5);
        assertEquals(10, poor.count());
        CaravanPlanner.Plan broke = CaravanPlanner.plan(from, to,
                0, 0, 64, 96, 5);
        assertNull(broke);
    }

    @Test
    void ironMinorValueCountsRealCurrency() {
        Map<String, Integer> counts = counts(
                "minecraft:iron_nugget", 10,
                "minecraft:iron_ingot", 2,
                "minecraft:iron_block", 1,
                "minecraft:gold_nugget", 100,
                "minecraft:diamond", 5);
        assertEquals(10 + 18 + 81, CaravanPlanner.ironMinorValue(counts));
        assertEquals(0, CaravanPlanner.ironMinorValue(Map.of()));
    }
}
