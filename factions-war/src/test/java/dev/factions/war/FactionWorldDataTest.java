package dev.factions.war;

import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FactionWorldDataTest {

    private static ResourceKey<Level> dim(String path) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(path));
    }

    @Test
    void storageLinkAndNearest() {
        FactionWorldData d = new FactionWorldData();
        ResourceKey<Level> overworld = dim("minecraft:overworld");
        d.linkStorage(overworld, new BlockPos(10, -60, 10));
        d.linkStorage(overworld, new BlockPos(40, -60, 40));
        assertTrue(d.isStorage(overworld, new BlockPos(10, -60, 10)));
        assertEquals(new BlockPos(10, -60, 10), d.nearestStorage(overworld, new BlockPos(12, -60, 12)));
        assertNull(d.nearestStorage(dim("minecraft:the_nether"), new BlockPos(0, 0, 0)));
    }

    @Test
    void depositsAddRemoveAndRoundtrip() {
        FactionWorldData d = new FactionWorldData();
        ResourceKey<Level> overworld = dim("minecraft:overworld");
        d.addDeposit(overworld, new BlockPos(5, 0, 5));
        d.addDeposit(overworld, new BlockPos(5, 0, 5));
        assertEquals(1, d.depositsIn(overworld).size());
        d.removeDeposit(overworld, new BlockPos(5, 0, 5));
        assertEquals(0, d.depositsIn(overworld).size());

        d.addDeposit(overworld, new BlockPos(7, -16, 9));
        d.linkStorage(overworld, new BlockPos(0, -60, 0));
        FactionWorldData restored = FactionWorldData.load(d.save(null), null);
        assertEquals(1, restored.depositsIn(overworld).size());
        assertTrue(restored.isStorage(overworld, new BlockPos(0, -60, 0)));
        assertFalse(restored.isStorage(overworld, new BlockPos(1, -60, 0)));
    }
}
