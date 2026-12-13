package dev.factions.war;

import dev.factions.war.diplomacy.DiplomacyState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiplomacyStateTest {

    @Test
    void warAndAllianceBounds() {
        assertEquals(DiplomacyState.WAR, DiplomacyState.of(-100));
        assertEquals(DiplomacyState.WAR, DiplomacyState.of(-60));
        assertEquals(DiplomacyState.HOSTILE, DiplomacyState.of(-59));
        assertEquals(DiplomacyState.NEUTRAL, DiplomacyState.of(0));
        assertEquals(DiplomacyState.PEACE, DiplomacyState.of(10));
        assertEquals(DiplomacyState.FRIENDSHIP, DiplomacyState.of(40));
        assertEquals(DiplomacyState.ALLIANCE, DiplomacyState.of(70));
        assertEquals(DiplomacyState.ALLIANCE, DiplomacyState.of(100));
    }

    @Test
    void clamping() {
        assertEquals(-100, DiplomacyState.clamp(-150));
        assertEquals(100, DiplomacyState.clamp(150));
        assertEquals(5, DiplomacyState.clamp(5));
    }

    @Test
    void helpers() {
        assertTrue(DiplomacyState.of(-100).isAtWar());
        assertFalse(DiplomacyState.of(0).isAtWar());
        assertTrue(DiplomacyState.of(80).isFriendly());
        assertFalse(DiplomacyState.of(30).isFriendly());
    }
}
