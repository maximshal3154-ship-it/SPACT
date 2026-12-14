package dev.factions.war;

import dev.factions.war.family.Family;
import dev.factions.war.family.FamilyPolicy;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Family rules (spec 22): pairing, planned children 1..max, births only below
 * the plan.
 */
public class FamilyPolicyTest {

    @Test
    void pairingRequiresBothUnpaired() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(FamilyPolicy.canPair(a, b, false, false));
        assertFalse(FamilyPolicy.canPair(a, b, true, false));
        assertFalse(FamilyPolicy.canPair(a, b, false, true));
        assertFalse(FamilyPolicy.canPair(a, a, false, false));
    }

    @Test
    void targetChildrenIsBetweenOneAndMax() {
        for (int roll = 0; roll < 40; roll++) {
            int t = FamilyPolicy.targetChildren(4, roll);
            assertTrue(t >= 1 && t <= 4);
        }
        for (int roll = 0; roll < 10; roll++) {
            assertEquals(1, FamilyPolicy.targetChildren(1, roll));
        }
        assertEquals(4, FamilyPolicy.targetChildren(4, 3));
    }

    @Test
    void childOnlyBelowPlan() {
        Family f = new Family("fam_test", UUID.randomUUID(), UUID.randomUUID(), 2);
        assertTrue(FamilyPolicy.canHaveChild(f));
        UUID c1 = UUID.randomUUID();
        UUID c2 = UUID.randomUUID();
        f.addChild(c1);
        assertTrue(FamilyPolicy.canHaveChild(f));
        f.addChild(c2);
        assertFalse(FamilyPolicy.canHaveChild(f));
        f.addChild(UUID.randomUUID());
        assertEquals(2, f.children().size());
        assertTrue(f.includes(c1) && f.includes(c2));
        assertFalse(f.includes(UUID.randomUUID()));
    }

    @Test
    void familyNbtRoundtrip() {
        Family f = new Family("fam_x", UUID.randomUUID(), UUID.randomUUID(), 3);
        UUID child = UUID.randomUUID();
        f.addChild(child);
        var tag = f.save(null);
        Family loaded = Family.load(tag, null);
        assertEquals(f.id(), loaded.id());
        assertEquals(f.partnerA(), loaded.partnerA());
        assertEquals(f.partnerB(), loaded.partnerB());
        assertEquals(f.targetChildren(), loaded.targetChildren());
        assertEquals(1, loaded.children().size());
        assertEquals(child, loaded.children().get(0));
    }
}
