package dev.factions.war.military;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BattlePolicyTest {

    @Test
    void freshSideHasFullMorale() {
        assertEquals(100, BattlePolicy.morale(5, 5, 0, 0));
    }

    @Test
    void ownCasualtiesDrainMorale() {
        assertEquals(80, BattlePolicy.morale(5, 5, 1, 0));
        assertEquals(60, BattlePolicy.morale(5, 5, 2, 0));
    }

    @Test
    void enemyCasualtiesLiftMorale() {
        assertEquals(100, BattlePolicy.morale(5, 5, 0, 1));
    }

    @Test
    void numericalSuperiorityShiftsMorale() {
        assertEquals(100, BattlePolicy.morale(6, 4, 0, 0));
        assertEquals(80, BattlePolicy.morale(4, 6, 0, 0));
    }

    @Test
    void moraleIsClamped() {
        assertEquals(0, BattlePolicy.morale(0, 5, 5, 0));
        assertEquals(100, BattlePolicy.morale(5, 0, 0, 5));
    }

    @Test
    void retreatBelowThresholdOnly() {
        assertTrue(BattlePolicy.retreatWanted(29, 30));
        assertFalse(BattlePolicy.retreatWanted(30, 30));
    }
}
