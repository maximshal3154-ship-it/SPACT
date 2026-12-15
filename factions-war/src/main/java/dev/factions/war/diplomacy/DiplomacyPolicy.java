package dev.factions.war.diplomacy;

import java.util.Random;

/**
 * Pure council decisions (spec 15.1, 21.1): tension cools on its own, wealthy
 * factions thaw relations with real gifts, and a long war ends in peace
 * offers. No world access, so every rule stays unit-testable.
 */
public final class DiplomacyPolicy {

    private DiplomacyPolicy() {
    }

    /** Per-pass passive drift; only unresolved hostility softens by itself. */
    public static int drift(DiplomacyState state) {
        if (state == DiplomacyState.HOSTILE || state == DiplomacyState.TENSION) {
            return 1;
        }
        return 0;
    }

    /**
     * A wealthy faction may send a diplomatic gift (real iron, spec 21.1) to a
     * non-war partner; gifts to an active enemy start only with a peace offer.
     */
    public static boolean giftWanted(DiplomacyState state, int senderIronMinor,
                                     int giftMinor, Random random) {
        if (state.isAtWar()) {
            return false;
        }
        if (senderIronMinor < giftMinor * 4) {
            return false;
        }
        return random.nextInt(100) < 40;
    }

    /** In a prolonged war a faction may sue for peace (spec 21.1). */
    public static boolean peaceOfferWanted(DiplomacyState state, int passesAtWar, Random random) {
        if (!state.isAtWar()) {
            return false;
        }
        if (passesAtWar < 4) {
            return false;
        }
        return random.nextInt(100) < 20;
    }
}
