package dev.factions.war;

import dev.factions.war.diplomacy.DiplomacyPolicy;
import dev.factions.war.diplomacy.DiplomacyState;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiplomacyPolicyTest {

    private static Random always(int value) {
        return new Random() {
            @Override
            public int nextInt(int bound) {
                return value;
            }
        };
    }

    @Test
    void onlyUnresolvedHostilitySoftens() {
        assertEquals(1, DiplomacyPolicy.drift(DiplomacyState.HOSTILE));
        assertEquals(1, DiplomacyPolicy.drift(DiplomacyState.TENSION));
        assertEquals(0, DiplomacyPolicy.drift(DiplomacyState.WAR));
        assertEquals(0, DiplomacyPolicy.drift(DiplomacyState.NEUTRAL));
        assertEquals(0, DiplomacyPolicy.drift(DiplomacyState.ALLIANCE));
    }

    @Test
    void giftsNeedWealthAndPeace() {
        assertFalse(DiplomacyPolicy.giftWanted(DiplomacyState.WAR, 10000, 27, always(0)));
        assertFalse(DiplomacyPolicy.giftWanted(DiplomacyState.HOSTILE, 100, 27, always(0)));
        assertTrue(DiplomacyPolicy.giftWanted(DiplomacyState.HOSTILE, 108, 27, always(0)));
        assertFalse(DiplomacyPolicy.giftWanted(DiplomacyState.NEUTRAL, 108, 27, always(99)));
    }

    @Test
    void peaceOffersComeOnlyAfterAProlongedWar() {
        assertFalse(DiplomacyPolicy.peaceOfferWanted(DiplomacyState.NEUTRAL, 100, always(0)));
        assertFalse(DiplomacyPolicy.peaceOfferWanted(DiplomacyState.WAR, 3, always(0)));
        assertTrue(DiplomacyPolicy.peaceOfferWanted(DiplomacyState.WAR, 4, always(0)));
        assertFalse(DiplomacyPolicy.peaceOfferWanted(DiplomacyState.WAR, 4, always(99)));
    }
}
