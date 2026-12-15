package dev.factions.war.infra;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * District registry (spec 12.1): named zones around a center point. Stage 9
 * stores and displays them; planners of later stages (expansion, defense,
 * trading) read them for decisions. Metadata only — no new blocks.
 */
public record District(String type, ResourceKey<Level> dim,
                       BlockPos center, int radius) {

    public static final Set<String> TYPES = Set.of(
            "residential", "farm", "industry", "trade",
            "military", "storage", "culture", "civic");

    public boolean contains(BlockPos pos) {
        return center.distSqr(new BlockPos(pos.getX(), center.getY(), pos.getZ()))
                <= (double) radius * radius;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", type);
        tag.putString("dim", dim.location().toString());
        tag.put("center", LongTag.valueOf(center.asLong()));
        tag.putInt("radius", radius);
        return tag;
    }

    @Nullable
    public static District load(CompoundTag tag) {
        String type = tag.getString("type");
        if (!TYPES.contains(type)) {
            return null;
        }
        try {
            ResourceKey<Level> dim = ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(tag.getString("dim")));
            return new District(type, dim, BlockPos.of(tag.getLong("center")),
                    Math.max(1, tag.getInt("radius")));
        } catch (Exception ex) {
            return null;
        }
    }

    public static ListTag saveAll(List<District> districts) {
        ListTag list = new ListTag();
        for (District d : districts) {
            list.add(d.save());
        }
        return list;
    }

    public static List<District> loadAll(ListTag list, HolderLookup.Provider registries) {
        List<District> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            District d = load(list.getCompound(i));
            if (d != null) {
                out.add(d);
            }
        }
        return out;
    }
}
