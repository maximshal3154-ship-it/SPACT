package dev.factions.war;

import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.diplomacy.StateTransition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateTransitionTest {

    @Test
    void quietChangesAreNotNewsworthy() {
        StateTransition t = StateTransition.of(DiplomacyState.TENSION, DiplomacyState.NEUTRAL);
        assertFalse(t.changed() == false || t.chronicleKey() != null);
        assertNull(StateTransition.of(DiplomacyState.NEUTRAL, DiplomacyState.NEUTRAL).chronicleKey());
        assertNull(StateTransition.of(DiplomacyState.HOSTILE, DiplomacyState.TENSION).chronicleKey());
        assertNull(StateTransition.of(DiplomacyState.PEACE, DiplomacyState.FRIENDSHIP).chronicleKey());
    }

    @Test
    void warAndPeaceAreRecorded() {
        assertEquals("faction.war",
                StateTransition.of(DiplomacyState.TENSION, DiplomacyState.WAR).chronicleKey());
        assertEquals("faction.peace",
                StateTransition.of(DiplomacyState.WAR, DiplomacyState.TENSION).chronicleKey());
        assertEquals("faction.peace",
                StateTransition.of(DiplomacyState.WAR, DiplomacyState.NEUTRAL).chronicleKey());
        assertNull(StateTransition.of(DiplomacyState.WAR, DiplomacyState.WAR).chronicleKey());
    }

    @Test
    void alliancesFormAndBreak() {
        assertEquals("faction.alliance",
                StateTransition.of(DiplomacyState.FRIENDSHIP, DiplomacyState.ALLIANCE).chronicleKey());
        assertEquals("faction.alliance_ended",
                StateTransition.of(DiplomacyState.ALLIANCE, DiplomacyState.FRIENDSHIP).chronicleKey());
        assertNull(StateTransition.of(DiplomacyState.ALLIANCE, DiplomacyState.ALLIANCE).chronicleKey());
    }

    @Test
    void transitionKeepsEnds() {
        StateTransition t = StateTransition.of(DiplomacyState.HOSTILE, DiplomacyState.WAR);
        assertEquals(DiplomacyState.HOSTILE, t.before());
        assertEquals(DiplomacyState.WAR, t.after());
        assertTrue(t.changed());
    }
}
