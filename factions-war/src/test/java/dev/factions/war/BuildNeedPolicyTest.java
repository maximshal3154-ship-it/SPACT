package dev.factions.war;

import dev.factions.war.build.Blueprints;
import dev.factions.war.build.BuildNeedPolicy;
import dev.factions.war.build.StyledBlueprints;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuildNeedPolicyTest {

    private static final Map<String, Map<String, Integer>> COSTS = Map.of(
            Blueprints.TOWNHALL, Map.of("minecraft:oak_planks", 40),
            Blueprints.CASTLE, Map.of("minecraft:stone_bricks", 80),
            StyledBlueprints.HOUSE, Map.of("minecraft:oak_planks", 30),
            StyledBlueprints.SHOP, Map.of("minecraft:chest", 4),
            StyledBlueprints.BARRACKS, Map.of("minecraft:oak_planks", 50),
            StyledBlueprints.FORT, Map.of("minecraft:cobblestone", 80),
            StyledBlueprints.WALL, Map.of("minecraft:cobblestone", 300));

    private static BuildNeedPolicy.Input input(int members, int food, boolean townhall,
                                               boolean castle, int houses, int shops,
                                               int barracks, int forts, boolean wall,
                                               boolean atWar, int wallMin,
                                               Map<String, Integer> storage) {
        return new BuildNeedPolicy.Input(members, food, townhall, castle, houses, shops,
                barracks, forts, wall, atWar, wallMin, storage, COSTS);
    }

    private static Map<String, Integer> fullStorage() {
        return Map.of("minecraft:oak_planks", 64, "minecraft:stone_bricks", 64,
                "minecraft:cobblestone", 64, "minecraft:chest", 8);
    }

    @Test
    void townhallComesFirstThenCastle() {
        BuildNeedPolicy.Input fresh = input(4, 10, false, false, 0, 0, 0, 0, false, false, 6, fullStorage());
        assertEquals(Blueprints.TOWNHALL, BuildNeedPolicy.desiredOrder(fresh).get(0));

        BuildNeedPolicy.Input withHall = input(4, 10, true, false, 3, 1, 0, 0, true, false, 6, fullStorage());
        assertEquals(List.of(Blueprints.CASTLE), BuildNeedPolicy.desiredOrder(withHall));
        assertEquals(Blueprints.TOWNHALL, BuildNeedPolicy.nextProject(fresh));
    }

    @Test
    void hungerPromotesShopBeforeHousing() {
        BuildNeedPolicy.Input hungry = input(4, 0, true, true, 0, 0, 0, 0, true, false, 6, fullStorage());
        assertEquals(StyledBlueprints.SHOP, BuildNeedPolicy.nextProject(hungry),
                "zero food and no shop: market first");
    }

    @Test
    void housingDemandFollowsPopulation() {
        BuildNeedPolicy.Input small = input(4, 20, true, true, 0, 1, 0, 0, true, false, 6, fullStorage());
        assertEquals(StyledBlueprints.HOUSE, BuildNeedPolicy.nextProject(small));

        BuildNeedPolicy.Input housed = input(4, 20, true, true, 3, 1, 0, 0, true, false, 6, fullStorage());
        assertTrue(BuildNeedPolicy.desiredOrder(housed).isEmpty(),
                "4 members demand 3 houses; satisfied council proposes nothing");
    }

    @Test
    void wallWantedInWarRegardlessOfPopulation() {
        BuildNeedPolicy.Input atWar = input(3, 20, true, true, 2, 1, 0, 0, false, true, 6, fullStorage());
        List<String> order = BuildNeedPolicy.desiredOrder(atWar);
        assertEquals(StyledBlueprints.WALL, order.get(0));
        assertTrue(order.contains(StyledBlueprints.BARRACKS));
        assertTrue(order.contains(StyledBlueprints.FORT));
    }

    @Test
    void wallNeedsPopulationInPeace() {
        BuildNeedPolicy.Input calm = input(3, 20, true, true, 2, 1, 0, 0, false, false, 6, fullStorage());
        assertTrue(BuildNeedPolicy.desiredOrder(calm).isEmpty());

        BuildNeedPolicy.Input grown = input(7, 20, true, true, 4, 1, 0, 0, false, false, 6, fullStorage());
        assertEquals(StyledBlueprints.WALL, BuildNeedPolicy.desiredOrder(grown).get(0));
    }

    @Test
    void missingMaterialBlocksThePlan() {
        BuildNeedPolicy.Input noPlanks = input(4, 20, false, false, 0, 0, 0, 0, false, false, 6,
                Map.of("minecraft:cobblestone", 64));
        assertNull(BuildNeedPolicy.nextProject(noPlanks),
                "townhall needs planks; absent material blocks the plan");
    }

    @Test
    void partialCoverageStillAllowsThePlan() {
        Map<String, Integer> sparse = Map.of(
                "minecraft:oak_planks", 12,
                "minecraft:stone_bricks", 64,
                "minecraft:cobblestone", 64,
                "minecraft:chest", 8);
        BuildNeedPolicy.Input partial = input(4, 20, false, false, 0, 0, 0, 0, false, false, 6, sparse);
        assertEquals(Blueprints.TOWNHALL, BuildNeedPolicy.nextProject(partial),
                "12 of 40 planks (30%) clears the 25% coverage gate");
    }
}
