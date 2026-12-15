package dev.factions.war;

import dev.factions.war.diplomacy.UnionPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnionPolicyTest {

    @Test
    void onlyDeepAlliancesUnite() {
        assertTrue(UnionPolicy.canUnion(85, 85, false, 0, false));
        assertFalse(UnionPolicy.canUnion(84, 85, false, 0, false), "relation below threshold");
        assertFalse(UnionPolicy.canUnion(90, 85, true, 0, false), "war blocks unions");
        assertFalse(UnionPolicy.canUnion(90, 85, false, 1, false),
                "an unpaid theft grudge blocks unions (user request)");
        assertFalse(UnionPolicy.canUnion(90, 85, false, 0, true),
                "player kingdoms never merge on their own");
    }

    @Test
    void smallerCivilizationIsAbsorbed() {
        assertArrayEquals(new String[]{"big", "small"},
                UnionPolicy.pickAbsorber("big", 10, "small", 4));
        assertArrayEquals(new String[]{"large", "tiny"},
                UnionPolicy.pickAbsorber("tiny", 2, "large", 9));
        assertArrayEquals(new String[]{"a", "b"},
                UnionPolicy.pickAbsorber("a", 5, "b", 5), "tie: first absorbs");
    }
}
