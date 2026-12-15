package dev.factions.war.military;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * One mobilized member (spec 17.1): remembers the prior profession so the NPC
 * can return to real work after the war. The roster lives in faction world
 * data; weapons stay real items carried by the NPC.
 */
public class MilitiaMember {

    private static final String TAG_UUID = "uuid";
    private static final String TAG_PREV = "prev";
    private static final String TAG_CLASS = "klass";

    private final UUID uuid;
    private final String priorProfession;
    private final String klass;

    public MilitiaMember(UUID uuid, String priorProfession, String klass) {
        this.uuid = uuid;
        this.priorProfession = priorProfession == null || priorProfession.isBlank()
                ? "unassigned" : priorProfession;
        this.klass = klass == null || klass.isBlank() ? "soldier" : klass;
    }

    public UUID uuid() {
        return uuid;
    }

    public String priorProfession() {
        return priorProfession;
    }

    public String klass() {
        return klass;
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putString(TAG_UUID, uuid.toString());
        tag.putString(TAG_PREV, priorProfession);
        tag.putString(TAG_CLASS, klass);
        return tag;
    }

    @Nullable
    public static MilitiaMember load(CompoundTag tag) {
        String klass = tag.getString(TAG_CLASS);
        if (klass.isBlank()) {
            return null;
        }
        try {
            return new MilitiaMember(UUID.fromString(tag.getString(TAG_UUID)),
                    tag.getString(TAG_PREV), klass);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
