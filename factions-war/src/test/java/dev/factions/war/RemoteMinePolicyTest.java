package dev.factions.war;

import dev.factions.war.remote.RemoteMinePolicy;
import dev.factions.war.remote.RemoteLedger;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RemoteMinePolicyTest {

    @Test
    void passIsBoundedByMinersCapDepositsAndBudget() {
        assertEquals(0, RemoteMinePolicy.blocksThisPass(0, 8, 100, 1000));
        assertEquals(3, RemoteMinePolicy.blocksThisPass(3, 8, 100, 1000));
        assertEquals(5, RemoteMinePolicy.blocksThisPass(5, 8, 100, 1000));
        assertEquals(8, RemoteMinePolicy.blocksThisPass(10, 8, 100, 1000));
        assertEquals(2, RemoteMinePolicy.blocksThisPass(5, 8, 2, 1000));
        assertEquals(4, RemoteMinePolicy.blocksThisPass(5, 8, 100, 4));
        assertEquals(0, RemoteMinePolicy.blocksThisPass(5, 8, 100, 0));
    }

    @Test
    void wholeToolsAreUsedUpButNeverMoreThanOwned() {
        assertEquals(0, RemoteMinePolicy.toolsUsedUp(59, 60, 1));
        assertEquals(1, RemoteMinePolicy.toolsUsedUp(60, 60, 1));
        assertEquals(1, RemoteMinePolicy.toolsUsedUp(120, 60, 1));
        assertEquals(2, RemoteMinePolicy.toolsUsedUp(120, 60, 2));
        assertEquals(1, RemoteMinePolicy.toolsUsedUp(600, 60, 1));
        assertEquals(0, RemoteMinePolicy.toolsUsedUp(600, 60, 0));
        assertEquals(0, RemoteMinePolicy.toolsUsedUp(10, 0, 5));
    }

    @Test
    void toolBudgetBlocksTracksPickaxesAndWear() {
        RemoteLedger ledger = new RemoteLedger();
        assertEquals(0, ledger.toolBudgetBlocks(60));
        ledger.setPickaxes(2);
        assertEquals(120, ledger.toolBudgetBlocks(60));
        ledger.addToolWear(90);
        assertEquals(30, ledger.toolBudgetBlocks(60));
    }

    @Test
    void ledgerNbtRoundTripKeepsQueueAndToolState() {
        RemoteLedger ledger = new RemoteLedger();
        ledger.addPendingFoodUnits(9);
        ledger.queueOre("minecraft:overworld", 123456789L, 42L);
        ledger.queueOre("minecraft:the_nether", -77L, 43L);
        ledger.setPickaxes(3);
        ledger.addToolWear(75);
        ledger.setLastFoodDay(12);

        RemoteLedger loaded = RemoteLedger.load(ledger.save(null));
        assertEquals(9, loaded.pendingFoodUnits());
        assertEquals(2, loaded.pendingOre().size());
        assertEquals("minecraft:overworld", loaded.pendingOre().get(0).dimension());
        assertEquals(123456789L, loaded.pendingOre().get(0).pos());
        assertEquals(42L, loaded.pendingOre().get(0).queuedAt());
        assertEquals(3, loaded.pickaxes());
        assertEquals(75, loaded.toolWear());
        assertEquals(12, loaded.lastFoodDay());
        assertTrue(loaded.toolBudgetBlocks(60) > 0);
    }
}
