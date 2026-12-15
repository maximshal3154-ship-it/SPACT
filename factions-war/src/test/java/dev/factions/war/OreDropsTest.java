package dev.factions.war;

import dev.factions.war.remote.OreDrops;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OreDropsTest {

    @Test
    void vanillaOresMapToTheirUnsmeltedDrops() {
        assertEquals("minecraft:raw_iron", OreDrops.dropFor("minecraft:iron_ore").itemId());
        assertEquals("minecraft:raw_gold", OreDrops.dropFor("minecraft:gold_ore").itemId());
        assertEquals("minecraft:diamond", OreDrops.dropFor("minecraft:diamond_ore").itemId());
        assertEquals("minecraft:coal", OreDrops.dropFor("minecraft:coal_ore").itemId());
        assertEquals("minecraft:emerald", OreDrops.dropFor("minecraft:emerald_ore").itemId());
    }

    @Test
    void deepslateVariantsYieldTheSameDrops() {
        assertEquals(OreDrops.dropFor("minecraft:iron_ore"),
                OreDrops.dropFor("minecraft:deepslate_iron_ore"));
        assertEquals(OreDrops.dropFor("minecraft:diamond_ore"),
                OreDrops.dropFor("minecraft:deepslate_diamond_ore"));
        assertTrue(OreDrops.isOre("minecraft:deepslate_redstone_ore"));
    }

    @Test
    void nonOresYieldNothing() {
        assertNull(OreDrops.dropFor("minecraft:stone"));
        assertNull(OreDrops.dropFor("minecraft:ancient_debris"));
        assertNull(OreDrops.dropFor("minecraft:diamond_block"));
        assertFalse(OreDrops.isOre("minecraft:oak_log"));
    }
}
