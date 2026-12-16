package dev.factions.war.member;

import dev.factions.war.ai.NpcMemory;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Persistent per-NPC profile (spec 5): faction, current assignment, skills, traits.
 * Skills grow from real activity in later stages; traits influence decisions.
 * Stored in FactionSaveData keyed by entity UUID. Professions are assignments,
 * never new entity classes (spec 6).
 */
public class MemberProfile {

    private String factionId = "";
    private String profession = "unassigned";
    private String name = "";
    private final Map<String, Integer> skills = new HashMap<>();
    private final Map<String, Integer> traits = new HashMap<>();
    private long joinedAt;
    private int loyalty = 70;
    private NpcMemory memory = new NpcMemory();

    public static final String SKILL_MINING = "mining";
    public static final String SKILL_FIGHTING = "fighting";
    public static final String SKILL_FARMING = "farming";
    public static final String SKILL_WOODCUTTING = "woodcutting";

    public static final String TRAIT_BRAVE = "brave";
    public static final String TRAIT_COWARDLY = "cowardly";
    public static final String TRAIT_HARDWORKING = "hardworking";
    public static final String TRAIT_LAZY = "lazy";

    public MemberProfile() {
    }

    public MemberProfile(String factionId, String profession, long joinedAt) {
        this.factionId = factionId == null ? "" : factionId;
        this.profession = profession == null ? "unassigned" : profession;
        this.joinedAt = joinedAt;
        // Simple initial traits; richer personality generation comes with stage 3.
        this.traits.put(TRAIT_HARDWORKING, 50);
        this.traits.put(TRAIT_BRAVE, 50);
    }

    @Nullable
    public String factionId() {
        return factionId.isEmpty() ? null : factionId;
    }

    public void setFactionId(String factionId) {
        this.factionId = factionId == null ? "" : factionId;
    }

    /** Personal name (spec 22); may be blank until {@code NpcNames.ensure} runs. */
    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name;
    }

    public String profession() {
        return profession;
    }

    public void setProfession(String profession) {
        this.profession = profession == null || profession.isBlank() ? "unassigned" : profession;
    }

    public int skill(String skill) {
        return skills.getOrDefault(skill, 0);
    }

    public void addSkill(String skill, int amount) {
        int v = Math.max(0, Math.min(100, skill(skill) + amount));
        if (v == 0) {
            skills.remove(skill);
        } else {
            skills.put(skill, v);
        }
    }

    public Map<String, Integer> skills() {
        return skills;
    }

    public Map<String, Integer> traits() {
        return traits;
    }

    public long joinedAt() {
        return joinedAt;
    }

    /** Social loyalty (spec 22, 25): 0..100, drives unrest and revolts. */
    public int loyalty() {
        return loyalty;
    }

    public void setLoyalty(int loyalty) {
        this.loyalty = Math.max(0, Math.min(100, loyalty));
    }

    /** Individual learned memory (stage 20.2); persisted with the profile. */
    public NpcMemory memory() {
        return memory;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("faction", factionId);
        tag.putString("profession", profession);
        tag.putString("name", name);
        CompoundTag sk = new CompoundTag();
        skills.forEach(sk::putInt);
        tag.put("skills", sk);
        CompoundTag tr = new CompoundTag();
        traits.forEach(tr::putInt);
        tag.put("traits", tr);
        tag.putLong("joined", joinedAt);
        tag.putInt("loyalty", loyalty);
        tag.put("memory", memory.save(registries));
        return tag;
    }

    @Nullable
    public static MemberProfile load(CompoundTag tag, HolderLookup.Provider registries) {
        MemberProfile p = new MemberProfile(
                tag.getString("faction"),
                tag.getString("profession"),
                tag.getLong("joined"));
        p.setName(tag.getString("name"));
        if (tag.contains("skills")) {
            CompoundTag sk = tag.getCompound("skills");
            for (String k : sk.getAllKeys()) {
                p.skills.put(k, sk.getInt(k));
            }
        }
        if (tag.contains("traits")) {
            CompoundTag tr = tag.getCompound("traits");
            for (String k : tr.getAllKeys()) {
                p.traits.put(k, tr.getInt(k));
            }
        }
        p.loyalty = tag.contains("loyalty") ? tag.getInt("loyalty") : 70;
        // Older saves without a memory subtag keep a fresh empty memory.
        if (tag.contains("memory")) {
            p.memory = NpcMemory.load(tag.getCompound("memory"), registries);
        }
        return p;
    }
}
