package dev.factions.war;

import dev.factions.war.military.MobilizationPlanner;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobilizationPlannerTest {

    @Test
    void swordMakesSoldier() {
        MobilizationPlanner.Plan plan = MobilizationPlanner.plan(true, true, true);
        assertEquals("soldier", plan.klass());
        assertEquals(0, plan.arrows());
    }

    @Test
    void bowWithArrowsMakesArcher() {
        MobilizationPlanner.Plan plan = MobilizationPlanner.plan(false, true, true);
        assertEquals("archer", plan.klass());
        assertEquals(MobilizationPlanner.ARROWS_PER_ARCHER, plan.arrows());
    }

    @Test
    void noWeaponsOrArrowsMeansNoDraft() {
        assertNull(MobilizationPlanner.plan(false, false, false));
        assertNull(MobilizationPlanner.plan(false, true, false));
        assertNull(MobilizationPlanner.plan(false, false, true));
    }

    @Test
    void targetSizeIsPercentOfMembersAtLeastOne() {
        assertEquals(3, MobilizationPlanner.targetSize(6, 50));
        assertEquals(1, MobilizationPlanner.targetSize(3, 50));
        assertEquals(1, MobilizationPlanner.targetSize(1, 50));
        assertEquals(0, MobilizationPlanner.targetSize(0, 50));
        assertEquals(0, MobilizationPlanner.targetSize(6, 0));
    }

    @Test
    void babiesLeadersAndCarriersAreExempt() {
        assertTrue(MobilizationPlanner.eligible(false, false, false));
        assertFalse(MobilizationPlanner.eligible(true, false, false));
        assertFalse(MobilizationPlanner.eligible(false, true, false));
        assertFalse(MobilizationPlanner.eligible(false, false, true));
    }
}
