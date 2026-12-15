package dev.factions.war;

import dev.factions.war.build.ArchStyles;
import dev.factions.war.build.Blueprint;
import dev.factions.war.build.Blueprints;
import dev.factions.war.build.StyledBlueprints;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StyledBlueprintsTest {

    @Test
    void everyKindHasFourDistinctVariants() {
        for (String kind : new String[]{StyledBlueprints.HOUSE, StyledBlueprints.SHOP,
                StyledBlueprints.BARRACKS, StyledBlueprints.FORT}) {
            Set<String> names = new HashSet<>();
            for (int v = 0; v < 4; v++) {
                Blueprint b = StyledBlueprints.generate(kind,
                        ArchStyles.of(ArchStyles.INDEPENDENT_CLAN).get(v), v);
                assertTrue(b.size() > 0, kind + " variant " + v + " must have blocks");
                names.add(b.name());
            }
            assertEquals(4, names.size(), kind + " must produce 4 distinct types");
        }
    }

    @Test
    void typeNamesRoundTripThroughBlueprintsByName() {
        String name = StyledBlueprints.typeName(StyledBlueprints.HOUSE,
                ArchStyles.of("bone_kingdom").get(2), 2);
        Blueprint parsed = Blueprints.byName(name);
        assertNotNull(parsed);
        assertEquals(name, parsed.name());
        assertTrue(parsed.size() > 0);
    }

    @Test
    void parseRejectsGarbage() {
        assertNull(Blueprints.byName("house@not_a_style#0"));
        assertNull(Blueprints.byName("dragon@homestead#0"));
        assertNull(Blueprints.byName("house@homestead#banana"));
        assertNull(Blueprints.byName(null));
        assertNull(Blueprints.byName("plain"));
    }

    @Test
    void wallRingHasGateTowersAndBattlements() {
        Blueprint wall = Blueprints.byName(StyledBlueprints.typeName(
                StyledBlueprints.WALL, ArchStyles.of(ArchStyles.INDEPENDENT_CLAN).get(0), 0));
        assertNotNull(wall);
        assertTrue(wall.size() > 300, "wall must be a substantial ring");

        Set<String> cells = new HashSet<>();
        for (Blueprint.Placement p : wall.placements()) {
            cells.add(p.rel().getX() + "," + p.rel().getY() + "," + p.rel().getZ());
        }
        // south gate opening x=8..10, y=1..3, z=0 must be empty
        for (int x = 8; x <= 10; x++) {
            for (int y = 1; y <= 3; y++) {
                assertTrue(!cells.contains(x + "," + y + ",0"),
                        "gate opening must not contain blocks");
            }
        }
        // floor along the ring
        assertTrue(cells.contains("5,0,0"));
        // corner tower accent cap and light
        assertTrue(cells.contains("0,5,0"));
        assertTrue(cells.contains("1,6,1"));
        // gate post accent
        assertTrue(cells.contains("7,4,0"));
        assertTrue(cells.contains("11,4,0"));
    }

}
