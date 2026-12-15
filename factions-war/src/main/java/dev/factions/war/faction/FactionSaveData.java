package dev.factions.war.faction;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.diplomacy.DiplomacyManager;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Single SavedData entry holding all Factions War world state for now:
 * factions, diplomacy, member profiles, chronicle (spec 33).
 */
public class FactionSaveData extends SavedData {

    public static final String DATA_NAME = "factionswar";

    private final Map<String, Faction> factions = new HashMap<>();
    private DiplomacyManager diplomacy = new DiplomacyManager();
    private final Map<UUID, MemberProfile> profiles = new HashMap<>();
    private final Map<String, FactionWorldData> worldData = new HashMap<>();
    private final List<ChronicleEvent> chronicle = new ArrayList<>();
    private int chronicleLimit = 1000;
    private int nextCivNumber = 1;

    public FactionWorldData getOrCreateWorldData(String factionId) {
        return worldData.computeIfAbsent(factionId, k -> {
            setDirty();
            return new FactionWorldData();
        }).withDirtyHook(this::setDirty);
    }

    @Nullable
    public FactionWorldData getWorldData(String factionId) {
        return worldData.get(factionId);
    }

    public static FactionSaveData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(FactionSaveData::new, FactionSaveData::load, null),
                DATA_NAME);
    }

    // --- factions -----------------------------------------------------------

    public void putFaction(Faction faction) {
        factions.put(faction.id().value(), faction);
        setDirty();
    }

    @Nullable
    public Faction getFaction(String id) {
        return factions.get(id);
    }

    /** Civilizations get numbered in founding order (user request). */
    public int nextCivNumber() {
        int n = nextCivNumber;
        nextCivNumber++;
        setDirty();
        return n;
    }

    public boolean removeFaction(String id) {
        boolean removed = factions.remove(id) != null;
        if (removed) {
            setDirty();
        }
        return removed;
    }

    public Map<String, Faction> factions() {
        return Collections.unmodifiableMap(factions);
    }

    // --- diplomacy ----------------------------------------------------------

    public DiplomacyManager diplomacy() {
        return diplomacy;
    }

    // --- profiles -----------------------------------------------------------

    @Nullable
    public MemberProfile getProfile(UUID uuid) {
        return profiles.get(uuid);
    }

    public MemberProfile getOrCreateProfile(UUID uuid, String factionId, long gameTime) {
        return profiles.computeIfAbsent(uuid, u -> {
            setDirty();
            return new MemberProfile(factionId, "unassigned", gameTime);
        });
    }

    public void putProfile(UUID uuid, MemberProfile profile) {
        profiles.put(uuid, profile);
        setDirty();
    }

    public Map<UUID, MemberProfile> profiles() {
        return Collections.unmodifiableMap(profiles);
    }

    // --- chronicle ----------------------------------------------------------

    public void addChronicleEvent(ChronicleEvent event) {
        chronicle.add(event);
        while (chronicle.size() > chronicleLimit) {
            chronicle.remove(0);
        }
        setDirty();
    }

    public List<ChronicleEvent> chronicle() {
        return Collections.unmodifiableList(chronicle);
    }

    public int chronicleLimit() {
        return chronicleLimit;
    }

    public void setChronicleLimit(int limit) {
        this.chronicleLimit = Math.max(10, limit);
    }

    // --- persistence --------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag facs = new CompoundTag();
        for (Faction f : factions.values()) {
            facs.put(f.id().value(), f.save(new CompoundTag(), registries));
        }
        tag.put("factions", facs);
        tag.put("diplomacy", diplomacy.save(new CompoundTag(), registries));

        CompoundTag profs = new CompoundTag();
        for (Map.Entry<UUID, MemberProfile> e : profiles.entrySet()) {
            profs.put(e.getKey().toString(), e.getValue().save(registries));
        }
        tag.put("profiles", profs);

        CompoundTag wd = new CompoundTag();
        for (Map.Entry<String, FactionWorldData> e : worldData.entrySet()) {
            wd.put(e.getKey(), e.getValue().save(registries));
        }
        tag.put("worldData", wd);

        ListTag chron = new ListTag();
        for (ChronicleEvent e : chronicle) {
            chron.add(e.save(registries));
        }
        tag.put("chronicle", chron);
        tag.putInt("chronicleLimit", chronicleLimit);
        tag.putInt("nextCivNumber", nextCivNumber);
        return tag;
    }

    public static FactionSaveData load(CompoundTag tag, HolderLookup.Provider registries) {
        FactionSaveData data = new FactionSaveData();
        if (tag.contains("factions")) {
            CompoundTag facs = tag.getCompound("factions");
            for (String key : facs.getAllKeys()) {
                Faction f = Faction.load(facs.getCompound(key), registries);
                if (f != null) {
                    data.factions.put(key, f);
                }
            }
        }
        if (tag.contains("diplomacy")) {
            data.diplomacy = DiplomacyManager.load(tag.getCompound("diplomacy"), registries);
        }
        if (tag.contains("profiles")) {
            CompoundTag profs = tag.getCompound("profiles");
            for (String key : profs.getAllKeys()) {
                try {
                    MemberProfile p = MemberProfile.load(profs.getCompound(key), registries);
                    if (p != null) {
                        data.profiles.put(UUID.fromString(key), p);
                    }
                } catch (IllegalArgumentException ignored) {
                    // malformed uuid: drop the entry rather than fail the load
                }
            }
        }
        if (tag.contains("worldData")) {
            CompoundTag wd = tag.getCompound("worldData");
            for (String key : wd.getAllKeys()) {
                data.worldData.put(key, FactionWorldData.load(wd.getCompound(key), registries)
                        .withDirtyHook(data::setDirty));
            }
        }
        if (tag.contains("chronicle")) {
            ListTag chron = tag.getList("chronicle", CompoundTag.TAG_COMPOUND);
            for (int i = 0; i < chron.size(); i++) {
                data.chronicle.add(ChronicleEvent.load(chron.getCompound(i)));
            }
        }
        if (tag.contains("chronicleLimit")) {
            data.chronicleLimit = Math.max(10, tag.getInt("chronicleLimit"));
        }
        if (tag.contains("nextCivNumber")) {
            data.nextCivNumber = Math.max(1, tag.getInt("nextCivNumber"));
        }
        return data;
    }
}
