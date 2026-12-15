package dev.factions.war.job;

import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.server.MinecraftServer;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Job assignment service (spec 5.1, 15): periodically audits real storage
 * contents, computes vacancies from the demand model and assigns unassigned
 * member profiles. Runs rarely; assignment changes a profile, never an entity.
 */
public final class JobBoard {

    private JobBoard() {
    }

    public static void tick(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            tickFaction(server, data, faction);
        }
    }

    private static void tickFaction(MinecraftServer server, FactionSaveData data, Faction faction) {
        if (!faction.governanceMode().councilAllowed()) {
            return;
        }
        Map<JobType, Integer> current = new EnumMap<>(JobType.class);
        int npcMembers = 0;
        java.util.List<UUID> unassigned = new java.util.ArrayList<>();
        for (UUID member : faction.members()) {
            if (server.getPlayerList().getPlayer(member) != null) {
                continue;
            }
            npcMembers++;
            MemberProfile profile = data.getProfile(member);
            JobType job = profile == null
                    ? JobType.UNASSIGNED
                    : JobType.parse(profile.profession());
            if (job == JobType.UNASSIGNED) {
                unassigned.add(member);
            } else {
                current.merge(job, 1, Integer::sum);
            }
        }
        if (npcMembers == 0 || unassigned.isEmpty()) {
            return;
        }
        dev.factions.war.faction.FactionWorldData worldData =
                data.getOrCreateWorldData(faction.id().value());
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        Map<JobType, Integer> vacancies = VacancyModel.computeVacancies(counts, npcMembers, current,
                dev.factions.war.build.ConstructionManager.activeSiteCount(worldData));

        for (Map.Entry<JobType, Integer> e : vacancies.entrySet()) {
            int slots = e.getValue();
            for (int i = 0; i < slots && !unassigned.isEmpty(); i++) {
                UUID candidate = pick(unassigned, e.getKey(), data);
                MemberProfile profile = data.getOrCreateProfile(candidate,
                        faction.id().value(), server.overworld().getGameTime());
                profile.setProfession(e.getKey().id());
                data.putProfile(candidate, profile);
                unassigned.remove(candidate);
            }
        }
    }

    /** Members with relevant skills get preference; otherwise nearest to front of list. */
    private static UUID pick(java.util.List<UUID> unassigned, JobType job, FactionSaveData data) {
        UUID best = null;
        int bestScore = -1;
        for (UUID uuid : unassigned) {
            MemberProfile p = data.getProfile(uuid);
            int score = p == null ? 0 : skillFor(p, job);
            if (score > bestScore) {
                bestScore = score;
                best = uuid;
            }
        }
        return best != null ? best : unassigned.get(0);
    }

    private static int skillFor(MemberProfile p, JobType job) {
        return switch (job) {
            case MINER -> p.skill(MemberProfile.SKILL_MINING);
            case FARMER -> p.skill("farming");
            case LUMBERJACK -> p.skill("woodcutting");
            case BUILDER -> p.skill("building");
            default -> 0;
        };
    }
}
