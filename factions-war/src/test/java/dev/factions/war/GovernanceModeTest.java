package dev.factions.war;

import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionId;
import dev.factions.war.faction.GovernanceMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GovernanceModeTest {

    @Test
    void parsesKnownModes() {
        assertEquals(GovernanceMode.AUTONOMOUS, GovernanceMode.parse("autonomous"));
        assertEquals(GovernanceMode.MANUAL, GovernanceMode.parse("MANUAL"));
        assertEquals(GovernanceMode.MIXED, GovernanceMode.parse(" Mixed "));
        assertNull(GovernanceMode.parse("chaos"));
        assertNull(GovernanceMode.parse(null));
    }

    @Test
    void onlyManualBlocksTheCouncil() {
        assertTrue(GovernanceMode.AUTONOMOUS.councilAllowed());
        assertTrue(GovernanceMode.MIXED.councilAllowed());
        assertFalse(GovernanceMode.MANUAL.councilAllowed());
    }

    /**
     * Player kingdom attributes survive the save/load cycle. The registries
     * provider is unused by Faction NBT code, so a stub is enough here.
     */
    @Test
    void factionNbtRoundTripKeepsKingAndMode() {
        Faction faction = new Faction(new FactionId("test_kingdom"), "Test Kingdom", "", 0xABCDEF, 42L);
        faction.setPlayerKing(true);
        faction.setGovernanceMode(GovernanceMode.MANUAL);
        faction.setCapital(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse("minecraft:overworld")), new BlockPos(1, 2, 3));

        CompoundTag tag = faction.save(new CompoundTag(), stubProvider());

        Faction loaded = Faction.load(tag, stubProvider());
        assertTrue(loaded != null);
        assertTrue(loaded.isPlayerKingdom());
        assertEquals(GovernanceMode.MANUAL, loaded.governanceMode());
        assertEquals("test_kingdom", loaded.id().value());
        assertEquals(new BlockPos(1, 2, 3), loaded.capitalPos());

        Faction legacy = Faction.load(new CompoundTag(), stubProvider());
        assertNull(legacy);
    }

    @Test
    void newFactionsDefaultToAutonomous() {
        Faction faction = new Faction(new FactionId("npc_state"), "NPC State", "", 0, 1L);
        assertFalse(faction.isPlayerKingdom());
        assertEquals(GovernanceMode.AUTONOMOUS, faction.governanceMode());
        faction.setGovernanceMode(null);
        assertEquals(GovernanceMode.AUTONOMOUS, faction.governanceMode());
    }

    @Nullable
    private static HolderLookup.Provider stubProvider() {
        return new HolderLookup.Provider() {
            @Override
            public java.util.stream.Stream<net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<?>>> listRegistries() {
                return java.util.stream.Stream.empty();
            }

            @Override
            public <T> java.util.Optional<HolderLookup.RegistryLookup<T>> lookup(
                    net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<? extends T>> registry) {
                return java.util.Optional.empty();
            }
        };
    }
}
