package dev.factions.war.military;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BattleTest {

    @Test
    void shrinkingCountsCountAsCasualties() {
        Battle battle = new Battle(0, 5, 4);
        battle.updateCounts(4, 4);
        assertEquals(4, battle.aliveA());
        assertEquals(1, battle.casualtiesA());
        assertEquals(0, battle.casualtiesB());
        battle.updateCounts(6, 4);
        assertEquals(6, battle.aliveA());
        assertEquals(1, battle.casualtiesA());
    }

    @Test
    void contactResetsDisengageCounter() {
        Battle battle = new Battle(0, 3, 3);
        for (int i = 0; i < 4; i++) {
            assertFalse(battle.onNoContact());
        }
        battle.onContact();
        assertFalse(battle.onNoContact());
        assertFalse(battle.onNoContact());
        assertFalse(battle.onNoContact());
        assertFalse(battle.onNoContact());
        assertTrue(battle.onNoContact());
    }

    @Test
    void retreatFlagsTrackSides() {
        Battle battle = new Battle(0, 3, 3);
        assertFalse(battle.bothRetreated());
        battle.markRetreated(true);
        assertFalse(battle.bothRetreated());
        battle.markRetreated(false);
        assertTrue(battle.bothRetreated());
    }

    @Test
    void moraleIsIndependentPerSide() {
        Battle battle = new Battle(0, 5, 5);
        battle.updateCounts(3, 5);
        assertTrue(battle.moraleA() < battle.moraleB());
        assertEquals(40, battle.moraleA());
        assertEquals(100, battle.moraleB());
    }
}
