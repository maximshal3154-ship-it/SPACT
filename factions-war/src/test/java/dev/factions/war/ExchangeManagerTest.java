package dev.factions.war;

import dev.factions.war.economy.ExchangeManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExchangeManagerTest {

    @Test
    void balancedReservesGiveBaseRate() {
        assertEquals(3, ExchangeManager.rate(729, 729, 3));
        assertEquals(3, ExchangeManager.rate(0, 0, 3));
    }

    @Test
    void goldScarcityRaisesRateUpToNine() {
        assertTrue(ExchangeManager.rate(0, 100_000, 3) > 3);
        assertEquals(9, ExchangeManager.rate(0, 10_000_000, 3));
    }

    @Test
    void goldAbundanceLowersRateToOne() {
        assertEquals(1, ExchangeManager.rate(10_000_000, 0, 3));
    }

    @Test
    void rateNeverLeavesVanillaCraftingRange() {
        for (long gold : new long[]{0, 100, 72_900, 7_290_000}) {
            for (long iron : new long[]{0, 100, 72_900, 7_290_000}) {
                int rate = ExchangeManager.rate(gold, iron, 3);
                assertTrue(rate >= 1 && rate <= 9);
            }
        }
    }
}
