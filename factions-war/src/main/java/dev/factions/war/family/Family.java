package dev.factions.war.family;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One family (spec 22, 26): a pair of adult members and their children.
 * Pure data persisted through FactionWorldData.
 */
public final class Family {

    private final String id;
    private final UUID partnerA;
    private final UUID partnerB;
    private final int targetChildren;
    private final List<UUID> children = new ArrayList<>();

    public Family(String id, UUID partnerA, UUID partnerB, int targetChildren) {
        this.id = id;
        this.partnerA = partnerA;
        this.partnerB = partnerB;
        this.targetChildren = Math.max(1, targetChildren);
    }

    public String id() {
        return id;
    }

    public UUID partnerA() {
        return partnerA;
    }

    public UUID partnerB() {
        return partnerB;
    }

    public int targetChildren() {
        return targetChildren;
    }

    public List<UUID> children() {
        return Collections.unmodifiableList(children);
    }

    public boolean hasRoomForChild() {
        return children.size() < targetChildren;
    }

    public boolean includes(UUID member) {
        return partnerA.equals(member) || partnerB.equals(member) || children.contains(member);
    }

    public void addChild(UUID child) {
        if (hasRoomForChild()) {
            children.add(child);
        }
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("a", partnerA.toString());
        tag.putString("b", partnerB.toString());
        tag.putInt("target", targetChildren);
        ListTag kids = new ListTag();
        for (UUID c : children) {
            kids.add(StringTag.valueOf(c.toString()));
        }
        tag.put("children", kids);
        return tag;
    }

    public static Family load(CompoundTag tag, HolderLookup.Provider registries) {
        try {
            Family f = new Family(
                    tag.getString("id"),
                    UUID.fromString(tag.getString("a")),
                    UUID.fromString(tag.getString("b")),
                    tag.getInt("target"));
            ListTag kids = tag.getList("children", StringTag.TAG_STRING);
            for (int i = 0; i < kids.size(); i++) {
                f.children.add(UUID.fromString(kids.getString(i)));
            }
            return f;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
