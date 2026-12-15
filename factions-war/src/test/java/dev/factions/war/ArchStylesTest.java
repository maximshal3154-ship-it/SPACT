package dev.factions.war;

import dev.factions.war.build.ArchStyle;
import dev.factions.war.build.ArchStyles;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchStylesTest {

    @Test
    void everyPresetFactionHasFourStyles() {
        for (String faction : ArchStyles.presetFactions()) {
            assertEquals(4, ArchStyles.of(faction).size(), faction);
        }
        assertTrue(ArchStyles.presetFactions().size() >= 7);
    }

    @Test
    void unknownFactionFallsBackToIndependent() {
        List<ArchStyle> unknown = ArchStyles.of("some_player_faction");
        assertEquals(ArchStyles.of(ArchStyles.INDEPENDENT_CLAN), unknown);
        assertEquals("homestead", unknown.get(0).id());
    }

    @Test
    void byIdResolvesEveryRegisteredStyle() {
        for (String faction : ArchStyles.presetFactions()) {
            for (ArchStyle style : ArchStyles.of(faction)) {
                assertNotNull(ArchStyles.byId(style.id()));
            }
        }
        assertEquals(null, ArchStyles.byId("not_a_style"));
    }

    @Test
    void styleBlocksAreVanillaNamespaced() {
        for (String faction : ArchStyles.presetFactions()) {
            for (ArchStyle s : ArchStyles.of(faction)) {
                for (String block : new String[]{s.wall(), s.accent(), s.floor(),
                        s.roof(), s.door(), s.light()}) {
                    assertTrue(block.startsWith("minecraft:"), block);
                }
            }
        }
    }
}
