package dev.factions.war.family;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pair formation (spec 22): unpaired adult members of a faction who meet in
 * the world (both entities loaded, within {@code familyPairRadius}) form a
 * family. A family plans 1..maxChildren children; natural births go into
 * families with room. Persisted through FactionWorldData.
 */
public final class FamilyManager {

    private FamilyManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.FAMILIES_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            tickFaction(server, data, faction);
        }
    }

    private static void tickFaction(MinecraftServer server, FactionSaveData data, Faction faction) {
        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
        List<UUID> unpaired = new ArrayList<>();
        for (UUID member : faction.members()) {
            if (server.getPlayerList().getPlayer(member) != null) {
                continue;
            }
            MemberProfile profile = data.getProfile(member);
            if (profile == null) {
                continue;
            }
            if (worldData.isPaired(member) || worldData.isChild(member)) {
                continue;
            }
            unpaired.add(member);
        }
        if (unpaired.size() < 2) {
            return;
        }
        double radiusSq = FactionsWarConfig.FAMILY_PAIR_RADIUS.get()
                * (double) FactionsWarConfig.FAMILY_PAIR_RADIUS.get();
        for (int i = 0; i < unpaired.size(); i++) {
            UUID first = unpaired.get(i);
            if (worldData.isPaired(first)) {
                continue;
            }
            Entity a = findEntity(server, first);
            if (a == null) {
                continue;
            }
            for (int j = i + 1; j < unpaired.size(); j++) {
                UUID other = unpaired.get(j);
                if (!FamilyPolicy.canPair(first, other,
                        worldData.isPaired(first), worldData.isPaired(other))) {
                    continue;
                }
                Entity b = findEntity(server, other);
                if (b == null || b.level() != a.level()
                        || b.distanceToSqr(a) > radiusSq) {
                    continue;
                }
                formFamily(server, worldData, first, other);
                break;
            }
        }
    }

    private static void formFamily(MinecraftServer server, FactionWorldData worldData,
                                   UUID a, UUID b) {
        int target = FamilyPolicy.targetChildren(
                FactionsWarConfig.FAMILY_MAX_CHILDREN.get(),
                server.overworld().random.nextInt(
                        Math.max(1, FactionsWarConfig.FAMILY_MAX_CHILDREN.get())));
        String familyId = "fam_" + Long.toHexString(
                server.overworld().getGameTime()) + "_"
                + Long.toHexString(a.getLeastSignificantBits() & 0xFFFF);
        worldData.createFamily(familyId, a, b, target);
        FactionManager.data(server).addChronicleEvent(
                new ChronicleEvent(
                        server.overworld().getGameTime(),
                        ChronicleEvent.TYPE_FAMILY,
                        "faction.family_founded",
                        List.of(familyId),
                        ""));
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(id);
            if (e != null) {
                return e;
            }
        }
        return null;
    }
}
