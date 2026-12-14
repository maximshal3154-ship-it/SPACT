package dev.factions.war;

import dev.factions.war.population.PopulationPolicy;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Natural population growth rules: breeding pair required, cap respected,
 * food physically paid for, species picked strictly from the faction preset.
 */
public class PopulationPolicyTest {

    @Test
    void singleMemberNeverGrows() {
        assertEquals(0, PopulationPolicy.births(1, 100, 3, 24, 1, 5, true));
        assertEquals(0, PopulationPolicy.births(0, 100, 3, 24, 1, 5, true));
    }

    @Test
    void capIsRespected() {
        assertEquals(0, PopulationPolicy.births(24, 100, 3, 24, 1, 5, true));
        assertEquals(1, PopulationPolicy.births(23, 100, 3, 24, 1, 5, true));
        assertEquals(0, PopulationPolicy.births(50, 100, 3, 24, 4, 5, true));
    }

    @Test
    void foodIsRequired() {
        assertEquals(0, PopulationPolicy.births(5, 0, 3, 24, 1, 5, true));
        assertEquals(0, PopulationPolicy.births(5, 2, 3, 24, 1, 5, true));
        assertEquals(1, PopulationPolicy.births(5, 3, 3, 24, 1, 5, true));
        assertEquals(3, PopulationPolicy.births(5, 9, 3, 24, 4, 5, true));
    }

    @Test
    void chanceGateBlocks() {
        assertEquals(0, PopulationPolicy.births(5, 100, 3, 24, 1, 5, false));
    }

    @Test
    void maxBirthsLimits() {
        assertEquals(2, PopulationPolicy.births(5, 300, 3, 24, 2, 5, true));
    }

    @Test
    void noHousingNoGrowth() {
        assertEquals(0, PopulationPolicy.births(5, 100, 3, 24, 1, 0, true));
        assertEquals(1, PopulationPolicy.births(5, 100, 3, 24, 4, 1, true));
        assertEquals(2, PopulationPolicy.births(5, 300, 3, 24, 4, 2, true));
    }

    @Test
    void invalidCostNeverGrows() {
        assertEquals(0, PopulationPolicy.births(5, 100, 0, 24, 1, 5, true));
        assertEquals(0, PopulationPolicy.births(5, 100, -1, 24, 1, 5, true));
    }

    @Test
    void weightedPickHonorsWeights() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("a", 0);
        weights.put("b", 100);
        Random rnd = new Random(42);
        for (int i = 0; i < 50; i++) {
            assertEquals("b", PopulationPolicy.pickWeighted(weights, rnd.nextDouble()));
        }
    }

    @Test
    void weightedPickNeverReturnsNegativeWeightEntry() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("x", -5);
        weights.put("y", 10);
        Random rnd = new Random(7);
        for (int i = 0; i < 20; i++) {
            assertEquals("y", PopulationPolicy.pickWeighted(weights, rnd.nextDouble()));
        }
    }

    @Test
    void emptyOrNullWeightsYieldNull() {
        assertNull(PopulationPolicy.pickWeighted(Map.of(), new Random().nextDouble()));
        assertNull(PopulationPolicy.pickWeighted(null, new Random().nextDouble()));
        Map<String, Integer> zero = new HashMap<>();
        zero.put("z", 0);
        assertNull(PopulationPolicy.pickWeighted(zero, new Random().nextDouble()));
    }

    @Test
    void weightedPickStaysWithinSet() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("minecraft:husk", 10);
        weights.put("minecraft:zombie", 40);
        weights.put("minecraft:skeleton", 35);
        Random rnd = new Random(123);
        for (int i = 0; i < 200; i++) {
            String pick = PopulationPolicy.pickWeighted(weights, rnd.nextDouble());
            assertTrue(weights.containsKey(pick));
        }
    }
}
