package dev.factions.war;

import dev.factions.war.work.CraftManager;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CraftManagerTest {

    @Test
    void threeWheatPlansBread() {
        CraftManager.Recipe recipe = CraftManager.planFor(Map.of("minecraft:wheat", 3));
        assertEquals("minecraft:bread", recipe.resultId());
        assertEquals(1, recipe.resultCount());
    }

    @Test
    void twoWheatIsNotEnough() {
        assertNull(CraftManager.planFor(Map.of("minecraft:wheat", 2)));
    }

    @Test
    void logPlansPlanks() {
        CraftManager.Recipe recipe = CraftManager.planFor(Map.of("minecraft:oak_log", 1));
        assertEquals("minecraft:oak_planks", recipe.resultId());
        assertEquals(4, recipe.resultCount());
    }

    @Test
    void ingotSplitsIntoNineNuggets() {
        assertEquals("minecraft:iron_nugget",
                CraftManager.planFor(Map.of("minecraft:iron_ingot", 1)).resultId());
        assertEquals("minecraft:gold_nugget",
                CraftManager.planFor(Map.of("minecraft:gold_ingot", 1)).resultId());
    }

    @Test
    void torchNeedsCoalAndStick() {
        assertNull(CraftManager.planFor(Map.of("minecraft:coal", 1)));
        CraftManager.Recipe recipe = CraftManager.planFor(
                Map.of("minecraft:coal", 1, "minecraft:stick", 1));
        assertEquals("minecraft:torch", recipe.resultId());
    }

    @Test
    void emptyCargoPlansNothing() {
        assertNull(CraftManager.planFor(Map.of()));
    }
}
