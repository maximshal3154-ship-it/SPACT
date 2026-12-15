package dev.factions.war;

import dev.factions.war.colony.ColonySitePolicy;
import dev.factions.war.colony.ColonyType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColonySitePolicyTest {

    @Test
    void coloniesNeedEnoughColonistsAndFreeSlots() {
        assertFalse(ColonySitePolicy.canFound(7, 0, 4), "below min colonists");
        assertTrue(ColonySitePolicy.canFound(8, 0, 4));
        assertFalse(ColonySitePolicy.canFound(20, 4, 4), "colony cap");
    }

    @Test
    void hungerFoundsAgriculturalColony() {
        assertEquals(ColonyType.AGRICULTURAL,
                ColonySitePolicy.pickType(3, 100, 2, 10),
                "food below one per member: farm colony");
        assertEquals(ColonyType.MINING,
                ColonySitePolicy.pickType(40, 5, 2, 10),
                "plenty of food but no ore: mining colony");
        assertEquals(ColonyType.UNIVERSAL,
                ColonySitePolicy.pickType(40, 100, 0, 10),
                "no market yet: universal colony");
        assertEquals(ColonyType.PRODUCTION,
                ColonySitePolicy.pickType(40, 100, 1, 10),
                "self-sufficient faction expands production");
    }
}
