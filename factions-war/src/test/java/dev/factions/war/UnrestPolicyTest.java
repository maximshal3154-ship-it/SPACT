package dev.factions.war;

import dev.factions.war.social.UnrestPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnrestPolicyTest {

    @Test
    void unrestIsInvertedAverageLoyalty() {
        assertEquals(50, UnrestPolicy.unrest(List.of(30, 70)));
        assertEquals(0, UnrestPolicy.unrest(List.of(100, 100)));
        assertEquals(100, UnrestPolicy.unrest(List.of(0)));
        assertEquals(0, UnrestPolicy.unrest(List.of()));
    }

    @Test
    void revoltNeedsLowLoyaltyEnoughPassesAndEnoughMembers() {
        assertTrue(UnrestPolicy.revoltWanted(10, UnrestPolicy.PASSES_TO_REVOLT, 25, 3, 6));
        assertFalse(UnrestPolicy.revoltWanted(30, UnrestPolicy.PASSES_TO_REVOLT, 25, 3, 6));
        assertFalse(UnrestPolicy.revoltWanted(10, 2, 25, 3, 6));
        assertFalse(UnrestPolicy.revoltWanted(10, UnrestPolicy.PASSES_TO_REVOLT, 25, 3, 4));
    }

    @Test
    void secedersAreLeastLoyalAndKeepMotherStateAlive() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();

        List<UUID> seceders = UnrestPolicy.pickSeceders(
                Map.of(a, 5, b, 10, c, 60, d, 70, e, 80), 25, 3);
        assertEquals(List.of(a, b), seceders);

        assertNull(UnrestPolicy.pickSeceders(
                Map.of(a, 50, b, 60, c, 70, d, 80, e, 90), 25, 3));

        assertEquals(List.of(a), UnrestPolicy.pickSeceders(
                Map.of(a, 5, b, 10, c, 20, d, 30, e, 40), 25, 4));
    }

    @Test
    void secessionOfNobodyIsNull() {
        assertNull(UnrestPolicy.pickSeceders(Map.of(), 25, 3));
    }
}
