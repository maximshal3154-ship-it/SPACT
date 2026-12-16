package dev.factions.war;

import dev.factions.war.military.ReadinessPolicy;
import dev.factions.war.military.ReadinessPolicy.Level;
import dev.factions.war.scout.ScoutIntel;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 20.3: scouting knowledge and readiness levels.
 */
class ScoutIntelTest {

    @Test
    void explorationMarksChunksAndDrivesNextTarget() {
        ScoutIntel intel = new ScoutIntel();
        intel.markExplored("minecraft:overworld", 0, 0);
        assertTrue(intel.isExplored("minecraft:overworld", 0, 0));
        assertFalse(intel.isExplored("minecraft:overworld", 1, 0));
        assertEquals(1, intel.exploredCount());
    }

    @Test
    void nextTargetSkipsExploredAndDangerousChunks() {
        ScoutIntel intel = new ScoutIntel();
        intel.markExplored("minecraft:overworld", 0, 0);
        intel.noteDanger("minecraft:overworld", 24, 64, 8, "hostiles", 10);
        List<int[]> candidates = List.of(
                new int[]{0, 0},    // explored
                new int[]{1, 0},    // inside danger radius (chunk 1,0 vs danger at chunk 1,0)
                new int[]{3, 2});   // free
        int[] next = ScoutIntel.nextTarget(candidates, intel.exploredChunks(),
                "minecraft:overworld", intel.dangers(), 0, 0, 1);
        assertNotNull(next);
        assertArrayEquals(new int[]{3, 2}, next);
        // When everything is explored or dangerous there is no target.
        intel.markExplored("minecraft:overworld", 3, 2);
        assertNull(ScoutIntel.nextTarget(candidates, intel.exploredChunks(),
                "minecraft:overworld", intel.dangers(), 0, 0, 1));
    }

    @Test
    void settlementsDeduplicatedAndBounded() {
        ScoutIntel intel = new ScoutIntel();
        intel.noteSettlement("beta", "minecraft:overworld", 100, 64, 100, 1);
        intel.noteSettlement("beta", "minecraft:overworld", 110, 64, 110, 2);
        assertEquals(1, intel.settlements().size(), "re-sighting the same settlement updates, not duplicates");
        assertEquals(2, intel.settlements().get(0).seenAt());
        for (int i = 0; i < 100; i++) {
            intel.noteSettlement("f" + i, "minecraft:overworld", i * 1000, 64, 0, i);
        }
        assertTrue(intel.settlements().size() <= ScoutIntel.MAX_SETTLEMENTS);
    }

    @Test
    void nbtRoundtrip() {
        ScoutIntel intel = new ScoutIntel();
        intel.markExplored("minecraft:overworld", 5, -7);
        intel.noteSettlement("gamma", "minecraft:overworld", 10, 64, 10, 42);
        intel.noteDanger("minecraft:overworld", 80, 64, 80, "hostiles", 43);
        CompoundTag tag = intel.save(null);
        ScoutIntel copy = ScoutIntel.load(tag, null);
        assertTrue(copy.isExplored("minecraft:overworld", 5, -7));
        assertEquals(1, copy.settlements().size());
        assertEquals("gamma", copy.settlements().get(0).factionId());
        assertEquals(1, copy.dangers().size());
    }

    @Test
    void readinessNeverHighWithoutRealCapabilities() {
        // A large population alone must not be HIGH (spec 16).
        ReadinessPolicy.Result horde = ReadinessPolicy.assess(
                0f, 0, 0, 20, 40, 0, 0);
        assertEquals(Level.LOW, horde.level());
        // Balanced capable civilization.
        ReadinessPolicy.Result strong = ReadinessPolicy.assess(
                5f, 12, 4, 12, 80, 64, 2);
        assertEquals(Level.HIGH, strong.level());
        assertTrue(strong.score() > 65);
        // Medium band exists.
        ReadinessPolicy.Result mid = ReadinessPolicy.assess(
                2f, 4, 2, 8, 60, 16, 0);
        assertTrue(mid.score() >= 0 && mid.score() < 100);
        // The weakest capability is named so players know what to fix.
        assertNotNull(horde.weakest());
        assertEquals("supplies", horde.weakest());
    }
}
