package dev.factions.war;

import dev.factions.war.build.Blueprint;
import dev.factions.war.build.Blueprints;
import dev.factions.war.build.ConstructionSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintTest {

    @Test
    void costsMatchPlacementCounts() {
        for (Blueprint blueprint : new Blueprint[]{Blueprints.townhall(), Blueprints.castle()}) {
            Map<String, Integer> counted = new java.util.HashMap<>();
            for (Blueprint.Placement p : blueprint.placements()) {
                counted.merge(p.blockId(), 1, Integer::sum);
            }
            assertEquals(counted, blueprint.costs());
        }
    }

    @Test
    void placementsAreSortedBottomUp() {
        for (Blueprint blueprint : new Blueprint[]{Blueprints.townhall(), Blueprints.castle()}) {
            int prevY = Integer.MIN_VALUE;
            for (Blueprint.Placement p : blueprint.placements()) {
                assertTrue(p.rel().getY() >= prevY);
                prevY = p.rel().getY();
            }
        }
    }

    @Test
    void townhallHasDoorAndNoTreasury() {
        Blueprint townhall = Blueprints.townhall();
        long doors = townhall.placements().stream()
                .filter(p -> p.blockId().equals("minecraft:oak_door"))
                .count();
        assertEquals(1, doors);
        assertNull(townhall.treasuryChestRel());
        assertTrue(townhall.costs().getOrDefault("minecraft:oak_planks", 0) > 100);
        assertTrue(townhall.size() > 100);
    }

    @Test
    void castleHasBasementTreasuryChest() {
        Blueprint castle = Blueprints.castle();
        assertNotNull(castle.treasuryChestRel());
        assertTrue(castle.treasuryChestRel().getY() < 0);
        long chests = castle.placements().stream()
                .filter(p -> p.blockId().equals("minecraft:chest"))
                .count();
        assertEquals(1, chests);
        Blueprint.Placement chest = castle.placements().stream()
                .filter(p -> p.blockId().equals("minecraft:chest"))
                .findFirst().orElseThrow();
        assertEquals(castle.treasuryChestRel(), chest.rel());
        assertTrue(castle.costs().getOrDefault("minecraft:cobblestone", 0) > 150);
    }

    @Test
    void castleExcavatesBasementRoomTopDown() {
        Blueprint castle = Blueprints.castle();
        assertEquals(19, castle.excavation().size());
        assertTrue(castle.excavation().contains(new BlockPos(4, -2, 4)));
        assertTrue(castle.excavation().contains(new BlockPos(6, 0, 6)));
        assertTrue(Blueprints.townhall().excavation().isEmpty());
        int prevY = Integer.MAX_VALUE;
        for (BlockPos cell : castle.excavation()) {
            assertTrue(cell.getY() <= prevY);
            prevY = cell.getY();
        }
    }

    @Test
    void byNameKnownAndUnknown() {
        assertNotNull(Blueprints.byName("townhall"));
        assertNotNull(Blueprints.byName("castle"));
        assertNull(Blueprints.byName("pyramid"));
    }

    @Test
    void siteRoundtripKeepsProgress() {
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse("minecraft:overworld"));
        ConstructionSite site = new ConstructionSite("roma", "castle", dim,
                new BlockPos(100, 64, -200));
        site.advance();
        site.advance();
        site.advanceDig();
        var tag = site.save(null);
        ConstructionSite loaded = ConstructionSite.load(tag);
        assertNotNull(loaded);
        assertEquals("roma", loaded.factionId());
        assertEquals("castle", loaded.type());
        assertEquals(dim, loaded.dimension());
        assertEquals(new BlockPos(100, 64, -200), loaded.origin());
        assertEquals(2, loaded.nextIndex());
        assertEquals(1, loaded.digIndex());
    }
}
