package dev.factions.war;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.StructureScanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureRegistryTest {

    private static ResourceKey<Level> dim(String path) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(path));
    }

    @Test
    void registerQueryRemove() {
        FactionWorldData d = new FactionWorldData();
        ResourceKey<Level> overworld = dim("minecraft:overworld");
        BlockPos furnacePos = new BlockPos(10, 64, 10);
        d.addStructure(overworld, furnacePos, StructureScanner.FURNACE);
        assertEquals(StructureScanner.FURNACE, d.structureAt(overworld, furnacePos));
        assertEquals(1, d.structureCount());
        d.addStructure(overworld, furnacePos, StructureScanner.SMOKER);
        assertEquals(1, d.structureCount());
        assertEquals(StructureScanner.SMOKER, d.structureAt(overworld, furnacePos));
        d.removeStructure(overworld, furnacePos);
        assertNull(d.structureAt(overworld, furnacePos));
        assertEquals(0, d.structureCount());
        d.removeStructure(overworld, furnacePos);
        assertEquals(0, d.structureCount());
    }

    @Test
    void nbtRoundtrip() {
        FactionWorldData d = new FactionWorldData();
        ResourceKey<Level> overworld = dim("minecraft:overworld");
        ResourceKey<Level> nether = dim("minecraft:the_nether");
        d.addStructure(overworld, new BlockPos(12, 65, -4), StructureScanner.FURNACE);
        d.addStructure(overworld, new BlockPos(14, 65, -2), StructureScanner.CRAFTING_TABLE);
        d.addStructure(nether, new BlockPos(0, 32, 0), StructureScanner.BLAST_FURNACE);
        d.linkStorage(overworld, new BlockPos(10, 64, 10));

        FactionWorldData restored = FactionWorldData.load(d.save(null), null);
        assertEquals(3, restored.structureCount());
        assertEquals(StructureScanner.FURNACE, restored.structureAt(overworld, new BlockPos(12, 65, -4)));
        assertEquals(StructureScanner.CRAFTING_TABLE,
                restored.structureAt(overworld, new BlockPos(14, 65, -2)));
        assertEquals(StructureScanner.BLAST_FURNACE,
                restored.structureAt(nether, new BlockPos(0, 32, 0)));
        assertEquals(1, restored.structuresByDim().get(nether).size());
        assertTrue(restored.isStorage(overworld, new BlockPos(10, 64, 10)));
    }

    @Test
    void kindCount() {
        FactionWorldData d = new FactionWorldData();
        ResourceKey<Level> overworld = dim("minecraft:overworld");
        d.addStructure(overworld, new BlockPos(1, 64, 1), StructureScanner.FURNACE);
        d.addStructure(overworld, new BlockPos(2, 64, 2), StructureScanner.FURNACE);
        d.addStructure(overworld, new BlockPos(3, 64, 3), StructureScanner.ANVIL);
        assertEquals(2, StructureScanner.count(d, StructureScanner.FURNACE));
        assertEquals(1, StructureScanner.count(d, StructureScanner.ANVIL));
        assertEquals(0, StructureScanner.count(d, StructureScanner.SMOKER));
    }
}
