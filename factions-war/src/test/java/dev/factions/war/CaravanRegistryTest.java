package dev.factions.war;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.trade.Caravan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaravanRegistryTest {

    private static ResourceKey<Level> overworld() {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    }

    private static Caravan caravan(long id, UUID carrier, Caravan.State state) {
        Caravan c = new Caravan(id, "independent_clan", "village_union",
                overworld(), new BlockPos(10, 64, 10), new BlockPos(120, 64, 130),
                "minecraft:wheat", 64, 3, carrier, 1000L, "unassigned");
        c.setLoaded(20);
        c.setState(state);
        return c;
    }

    @Test
    void addFindRemove() {
        FactionWorldData d = new FactionWorldData();
        UUID carrier = UUID.randomUUID();
        d.addCaravan(caravan(1, carrier, Caravan.State.LOADING));
        assertNotNull(d.caravanOfCarrier(carrier));
        assertEquals(1, d.caravans().size());
        assertTrue(d.caravans().get(0).active());
        d.addCaravan(caravan(1, carrier, Caravan.State.OUT));
        assertEquals(1, d.caravans().size());
        assertEquals(Caravan.State.OUT, d.caravanOfCarrier(carrier).state());
        assertNull(d.caravanOfCarrier(UUID.randomUUID()));
        d.removeCaravan(d.caravans().get(0));
        assertEquals(0, d.caravans().size());
    }

    @Test
    void nbtRoundtrip() {
        FactionWorldData d = new FactionWorldData();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        d.addCaravan(caravan(1, a, Caravan.State.LOADING));
        d.addCaravan(caravan(2, b, Caravan.State.BACK));
        Caravan second = d.caravans().get(1);
        second.setDelivered(30);
        second.addPaidMinor(90);

        FactionWorldData restored = FactionWorldData.load(d.save(null), null);
        assertEquals(2, restored.caravans().size());
        Caravan restoredSecond = restored.caravanOfCarrier(b);
        assertEquals(2, restoredSecond.id());
        assertEquals("independent_clan", restoredSecond.fromFaction());
        assertEquals("village_union", restoredSecond.toFaction());
        assertEquals("minecraft:wheat", restoredSecond.item());
        assertEquals(64, restoredSecond.count());
        assertEquals(3, restoredSecond.pricePerUnit());
        assertEquals(30, restoredSecond.delivered());
        assertEquals(90, restoredSecond.paidMinor());
        assertEquals(Caravan.State.BACK, restoredSecond.state());
        assertTrue(restoredSecond.active());
        assertEquals(new BlockPos(120, 64, 130), restoredSecond.toPos());
        assertNotNull(restored.caravanOfCarrier(a));
    }

    @Test
    void stateLifecycleAndTotals() {
        UUID carrier = UUID.randomUUID();
        Caravan c = caravan(1, carrier, Caravan.State.LOADING);
        assertTrue(c.active());
        c.setLoaded(64);
        c.setState(Caravan.State.OUT);
        assertTrue(c.active());
        c.setDelivered(60);
        c.addPaidMinor(180);
        assertEquals(64 * 3, c.totalValue());
        assertEquals(180, c.paidMinor());
        c.setState(Caravan.State.BACK);
        assertTrue(c.active());
        c.setState(Caravan.State.DONE);
        assertFalse(c.active());
        c.setState(Caravan.State.LOST);
        assertFalse(c.active());
        assertEquals(64, c.loaded());
        c.setLoaded(-5);
        assertEquals(0, c.loaded());
    }
}
