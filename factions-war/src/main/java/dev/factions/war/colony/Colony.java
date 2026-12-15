package dev.factions.war.colony;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * A claimed outpost of a faction (spec 14): a real world position plus its
 * kind. Pure data, persisted inside the faction's world data.
 */
public record Colony(
        String id,
        String factionId,
        ColonyType type,
        ResourceKey<Level> dimension,
        BlockPos pos,
        long founded) {

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("faction", factionId);
        tag.putString("type", type.name());
        tag.putString("dim", dimension.location().toString());
        tag.putLong("pos", pos.asLong());
        tag.putLong("founded", founded);
        return tag;
    }

    @Nullable
    public static Colony load(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains("id") || !tag.contains("type") || !tag.contains("dim")) {
            return null;
        }
        ColonyType type = ColonyType.parse(tag.getString("type"));
        ResourceKey<Level> dim = ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,
                ResourceLocation.parse(tag.getString("dim")));
        return new Colony(
                tag.getString("id"),
                tag.getString("faction"),
                type == null ? ColonyType.UNIVERSAL : type,
                dim,
                BlockPos.of(tag.getLong("pos")),
                tag.getLong("founded"));
    }
}
