package dev.factions.war;

import dev.factions.war.infra.WorldProtection;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldProtectionTest {

    private static WorldProtection.BlockFacts air() {
        return new WorldProtection.BlockFacts(true, false, false, true);
    }

    private static WorldProtection.BlockFacts log() {
        return new WorldProtection.BlockFacts(false, true, false, false);
    }

    private static WorldProtection.BlockFacts leaves() {
        return new WorldProtection.BlockFacts(false, false, true, false);
    }

    private static WorldProtection.BlockFacts natural() {
        return new WorldProtection.BlockFacts(false, false, false, true);
    }

    private static WorldProtection.BlockFacts manMade() {
        return new WorldProtection.BlockFacts(false, false, false, false);
    }

    @Test
    void logNextToPlanksIsProtected() {
        assertTrue(WorldProtection.protectedLog(true, air(), natural(), manMade(), air(), air(), air()));
        assertFalse(WorldProtection.hasManMadeNeighbour(air(), natural(), log(), leaves()));
    }

    @Test
    void logInForestIsFree() {
        assertFalse(WorldProtection.protectedLog(true, leaves(), air(), log(), natural(), air(), leaves()));
    }

    @Test
    void nonLogIsNeverProtected() {
        assertFalse(WorldProtection.protectedLog(false, manMade(), manMade(), manMade()));
    }

    @Test
    void manMadeClassification() {
        assertTrue(WorldProtection.isManMade(manMade()));
        assertFalse(WorldProtection.isManMade(air()));
        assertFalse(WorldProtection.isManMade(log()));
        assertFalse(WorldProtection.isManMade(leaves()));
        assertFalse(WorldProtection.isManMade(natural()));
    }

    @Test
    void everyNeighbourChecked() {
        WorldProtection.BlockFacts[] onlyLast = new WorldProtection.BlockFacts[6];
        for (int i = 0; i < 5; i++) {
            onlyLast[i] = air();
        }
        onlyLast[5] = manMade();
        assertTrue(WorldProtection.hasManMadeNeighbour(onlyLast));
    }
}
