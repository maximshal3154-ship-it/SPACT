package dev.factions.war.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * One construction project in the world (spec 11.2): a blueprint being built
 * block by block at a fixed origin. {@code nextIndex} is the persisted cursor
 * into the blueprint's placement list, so progress survives restarts and can
 * never be applied twice (spec 33.1).
 */
public class ConstructionSite {

    private final String factionId;
    private final String type;
    private final ResourceKey<Level> dimension;
    private final BlockPos origin;
    private int nextIndex;
    private int digIndex;
    private boolean done;

    public ConstructionSite(String factionId, String type,
                            ResourceKey<Level> dimension, BlockPos origin) {
        this.factionId = factionId;
        this.type = type;
        this.dimension = dimension;
        this.origin = origin.immutable();
    }

    public String factionId() {
        return factionId;
    }

    public String type() {
        return type;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public BlockPos origin() {
        return origin;
    }

    public int nextIndex() {
        return nextIndex;
    }

    public void advance() {
        nextIndex++;
    }

    /** Moves the cursor back so the builder re-verifies already passed work. */
    public void rewindTo(int index) {
        nextIndex = index;
    }

    /** Reopens a completed site whose world no longer matches its blueprint. */
    public void markActive() {
        done = false;
    }

    public int digIndex() {
        return digIndex;
    }

    public void advanceDig() {
        digIndex++;
    }

    public boolean done() {
        return done;
    }

    public void markDone() {
        done = true;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("faction", factionId);
        tag.putString("type", type);
        tag.putString("dim", dimension.location().toString());
        tag.put("pos", LongTag.valueOf(origin.asLong()));
        tag.putInt("next", nextIndex);
        tag.putInt("dig", digIndex);
        tag.putBoolean("done", done);
        return tag;
    }

    @Nullable
    public static ConstructionSite load(CompoundTag tag) {
        String faction = tag.getString("faction");
        String type = tag.getString("type");
        String dim = tag.getString("dim");
        if (faction.isBlank() || type.isBlank() || dim.isBlank()) {
            return null;
        }
        try {
            ResourceKey<Level> dimension = ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(dim));
            ConstructionSite site = new ConstructionSite(faction, type, dimension,
                    BlockPos.of(tag.getLong("pos")));
            site.nextIndex = Math.max(0, tag.getInt("next"));
            site.digIndex = Math.max(0, tag.getInt("dig"));
            site.done = tag.getBoolean("done");
            return site;
        } catch (Exception ex) {
            return null;
        }
    }
}
