package dev.factions.war.faction;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.diplomacy.DiplomacyManager;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * High-level faction operations on top of FactionSaveData. All operations write
 * through to SavedData and record chronicle events (spec 28).
 */
public final class FactionManager {

    private FactionManager() {
    }

    public static FactionSaveData data(MinecraftServer server) {
        return FactionSaveData.get(server);
    }

    /** Creates a faction; applies default relations from definitions if available. */
    public static Faction createFaction(MinecraftServer server, FactionId id, String name,
                                        String description, int color,
                                        @Nullable UUID leader,
                                        @Nullable ResourceKey<Level> capitalDim,
                                        @Nullable BlockPos capitalPos) {
        FactionSaveData data = data(server);
        long time = server.overworld().getGameTime();
        Faction faction = new Faction(id, name, description, color, time);
        faction.setCivNumber(data.nextCivNumber());
        faction.setLeader(leader);
        if (leader != null) {
            faction.addMember(leader);
            data.getOrCreateProfile(leader, id.value(), time);
        }
        faction.setCapital(capitalDim, capitalPos);
        data.putFaction(faction);

        FactionDefinition def = FactionDefinitionRegistry.get(id.value());
        if (def != null) {
            DiplomacyManager diplomacy = data.diplomacy();
            for (Map.Entry<String, Integer> e : def.defaultRelations().entrySet()) {
                if (data.getFaction(e.getKey()) != null) {
                    diplomacy.setRelation(id.value(), e.getKey(), e.getValue());
                }
            }
        }

        data.addChronicleEvent(new ChronicleEvent(
                time,
                ChronicleEvent.TYPE_FOUNDING,
                "faction.founding",
                List.of(id.value()),
                capitalPos == null ? "" : capitalPos.getX() + " " + capitalPos.getY() + " " + capitalPos.getZ()));
        return faction;
    }

    /**
     * Two civilizations merge into one (user request: unions as a war endgame):
     * members, storages, sites, deposits, colonies and militia move to the
     * absorber; the absorbed faction ceases to exist. Only AI factions may
     * unite, and only without unresolved grudges.
     */
    public static boolean union(MinecraftServer server, FactionSaveData data,
                                String absorberId, String absorbedId) {
        Faction absorber = data.getFaction(absorberId);
        Faction absorbed = data.getFaction(absorbedId);
        if (absorber == null || absorbed == null || absorberId.equals(absorbedId)) {
            return false;
        }
        if (absorber.isPlayerKingdom() || absorbed.isPlayerKingdom()) {
            return false;
        }
        absorber.transferMembersFrom(absorbed);
        for (UUID memberId : absorbed.members()) {
            dev.factions.war.member.MemberProfile profile = data.profiles().get(memberId);
            if (profile != null) {
                profile.setFactionId(absorberId);
            }
        }
        FactionWorldData from = data.getWorldData(absorbedId);
        if (from != null) {
            FactionWorldData into = data.getOrCreateWorldData(absorberId);
            into.absorbFrom(from);
        }
        data.addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_TREATY,
                "faction.union_formed",
                List.of(absorberId, absorbedId),
                ""));
        data.removeFaction(absorbedId);
        return true;
    }

    /** Joins an entity to a faction; returns false when faction or entity is invalid. */
    public static boolean joinFaction(MinecraftServer server, Faction faction, UUID entityId,
                                      @Nullable ServerPlayer commander) {
        FactionSaveData data = data(server);
        for (Faction other : data.factions().values()) {
            if (!other.id().equals(faction.id())) {
                other.removeMember(entityId);
            }
        }
        faction.addMember(entityId);
        data.getOrCreateProfile(entityId, faction.id().value(), server.overworld().getGameTime());
        data.addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_MEMBERSHIP,
                "faction.join",
                List.of(faction.id().value()),
                ""));
        return true;
    }

    @Nullable
    public static Faction factionOf(MinecraftServer server, UUID entityId) {
        FactionSaveData data = data(server);
        for (Faction f : data.factions().values()) {
            if (f.isMember(entityId)) {
                return f;
            }
        }
        return null;
    }

    public static void declareWar(MinecraftServer server, Faction a, Faction b) {
        dev.factions.war.diplomacy.DiplomacyOps.set(data(server),
                a.id().value(), b.id().value(), -100,
                server.overworld().getGameTime());
    }

    public static void makePeace(MinecraftServer server, Faction a, Faction b) {
        dev.factions.war.diplomacy.DiplomacyOps.set(data(server),
                a.id().value(), b.id().value(), 0,
                server.overworld().getGameTime());
    }
}
