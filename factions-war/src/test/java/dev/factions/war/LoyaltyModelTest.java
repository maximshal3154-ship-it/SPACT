package dev.factions.war;

import dev.factions.war.social.LoyaltyModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoyaltyModelTest {

    @Test
    void wellFedGrowsAndHungerShrinks() {
        assertEquals(LoyaltyModel.START + 1,
                LoyaltyModel.update(LoyaltyModel.START, true, 0, false, false, false, false));
        assertEquals(LoyaltyModel.START - 2,
                LoyaltyModel.update(LoyaltyModel.START, false, 0, false, false, false, false));
    }

    @Test
    void highTaxCostsLoyalty() {
        assertEquals(15, LoyaltyModel.TAX_COMFORT_LIMIT);
        assertEquals(LoyaltyModel.START,
                LoyaltyModel.update(LoyaltyModel.START, true, 20, false, false, false, false));
        assertTrue(LoyaltyModel.update(LoyaltyModel.START, true, 40, false, false, false, false)
                < LoyaltyModel.update(LoyaltyModel.START, true, 20, false, false, false, false));
        assertEquals(LoyaltyModel.START + 1,
                LoyaltyModel.update(LoyaltyModel.START, true, 15, false, false, false, false));
    }

    @Test
    void warDefeatAndUnassignedCostLoyaltyVictoryPays() {
        assertEquals(LoyaltyModel.START,
                LoyaltyModel.update(LoyaltyModel.START, true, 0, true, false, false, false));
        assertEquals(LoyaltyModel.START - 4,
                LoyaltyModel.update(LoyaltyModel.START, true, 0, false, true, false, false));
        assertEquals(LoyaltyModel.START + 4,
                LoyaltyModel.update(LoyaltyModel.START, true, 0, false, false, true, false));
        assertEquals(LoyaltyModel.START - 1,
                LoyaltyModel.update(LoyaltyModel.START, true, 0, false, false, false, true));
    }

    @Test
    void loyaltyStaysWithinBounds() {
        assertEquals(0, LoyaltyModel.update(0, false, 50, true, true, false, true));
        assertEquals(100, LoyaltyModel.update(100, true, 0, false, false, true, false));
        assertEquals(0, LoyaltyModel.clamp(-7));
        assertEquals(100, LoyaltyModel.clamp(700));
        assertEquals(42, LoyaltyModel.clamp(42));
    }
}
