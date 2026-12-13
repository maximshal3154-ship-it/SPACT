package dev.factions.war.diplomacy;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.Map;

/**
 * Pairwise relation values between factions, in [-100, +100] (spec 21).
 * Key format: sorted "idA|idB" so (a,b) and (b,a) share one entry.
 */
public class DiplomacyManager {

    private final Map<String, Integer> relations = new HashMap<>();

    public static String pairKey(String a, String b) {
        if (a.compareTo(b) <= 0) {
            return a + "|" + b;
        }
        return b + "|" + a;
    }

    public int relation(String a, String b) {
        return relations.getOrDefault(pairKey(a, b), 0);
    }

    public DiplomacyState state(String a, String b) {
        return DiplomacyState.of(relation(a, b));
    }

    public void setRelation(String a, String b, int value) {
        relations.put(pairKey(a, b), DiplomacyState.clamp(value));
    }

    public int changeRelation(String a, String b, int delta) {
        int newValue = DiplomacyState.clamp(relation(a, b) + delta);
        relations.put(pairKey(a, b), newValue);
        return newValue;
    }

    /** Relations of one faction to everyone else; returns id -> value. */
    public Map<String, Integer> relationsOf(String factionId) {
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<String, Integer> e : relations.entrySet()) {
            String[] parts = e.getKey().split("\\|", 2);
            if (parts[0].equals(factionId)) {
                out.put(parts[1], e.getValue());
            } else if (parts[1].equals(factionId)) {
                out.put(parts[0], e.getValue());
            }
        }
        return out;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag rel = new CompoundTag();
        relations.forEach(rel::putInt);
        tag.put("relations", rel);
        return tag;
    }

    public static DiplomacyManager load(CompoundTag tag, HolderLookup.Provider registries) {
        DiplomacyManager m = new DiplomacyManager();
        if (tag.contains("relations")) {
            CompoundTag rel = tag.getCompound("relations");
            for (String key : rel.getAllKeys()) {
                m.relations.put(key, rel.getInt(key));
            }
        }
        return m;
    }
}
