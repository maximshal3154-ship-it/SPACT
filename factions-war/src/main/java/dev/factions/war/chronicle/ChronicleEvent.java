package dev.factions.war.chronicle;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One recorded world event (spec 28). Pure data: time, type, participants,
 * place, cause/result text. Persisted through FactionSaveData.
 */
public record ChronicleEvent(
        long gameTime,
        String type,
        String message,
        List<String> participants,
        String place) {

    public static final String TYPE_FOUNDING = "founding";
    public static final String TYPE_WAR_DECLARED = "war_declared";
    public static final String TYPE_PEACE_MADE = "peace_made";
    public static final String TYPE_TREASURY = "treasury";
    public static final String TYPE_STORAGE = "storage";
    public static final String TYPE_MEMBERSHIP = "membership";
    public static final String TYPE_POPULATION = "population";
    public static final String TYPE_FAMILY = "family";
    public static final String TYPE_BUSINESS = "business";
    public static final String TYPE_BUILDING = "building";
    public static final String TYPE_CARAVAN = "caravan";
    public static final String TYPE_TREATY = "treaty";
    public static final String TYPE_MILITARY = "military";
    public static final String TYPE_BATTLE = "battle";
    public static final String TYPE_SOCIAL = "social";
    public static final String TYPE_REMOTE = "remote";

    public ChronicleEvent {
        participants = participants == null
                ? List.of() : Collections.unmodifiableList(new ArrayList<>(participants));
        message = message == null ? "" : message;
        type = type == null ? "misc" : type;
        place = place == null ? "" : place;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("time", gameTime);
        tag.putString("type", type);
        tag.putString("msg", message);
        ListTag parts = new ListTag();
        for (String p : participants) {
            parts.add(StringTag.valueOf(p));
        }
        tag.put("parts", parts);
        tag.putString("place", place);
        return tag;
    }

    public static ChronicleEvent load(CompoundTag tag) {
        List<String> parts = new ArrayList<>();
        if (tag.contains("parts")) {
            ListTag list = tag.getList("parts", StringTag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                parts.add(list.getString(i));
            }
        }
        return new ChronicleEvent(
                tag.getLong("time"),
                tag.getString("type"),
                tag.getString("msg"),
                parts,
                tag.getString("place"));
    }
}
