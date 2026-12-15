package dev.factions.war.social;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.diplomacy.DiplomacyOps;
import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionId;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.VacancyModel;
import dev.factions.war.member.FactionMembership;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.military.BattleManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Social simulation (stage 16, spec 22/25/26): loyalty per member from real
 * faction conditions, unrest tracking, revolts that split a state into two
 * factions with war relations, leader succession on death and dynasty names.
 * No new content is involved — everything is world data and chronicle records.
 */
public final class SocialManager {

    public static final String TYPE_SOCIAL = "social";

    /** Food items per member in storages that count as "well fed". */
    private static final int WELL_FOOD_PER_MEMBER = 2;

    private SocialManager() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!FactionsWarConfig.SUCCESSION_ENABLED.get()) {
            return;
        }
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide() || dead instanceof net.minecraft.server.level.ServerPlayer) {
            return;
        }
        MinecraftServer server = dead.getServer();
        if (server == null) {
            return;
        }
        FactionSaveData data = FactionManager.data(server);
        for (Faction faction : data.factions().values()) {
            if (dead.getUUID().equals(faction.leader())) {
                succeed(server, data, faction, dead.getUUID());
                return;
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.SOCIAL_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionManager.data(server);
        long now = server.overworld().getGameTime();
        for (Faction faction : List.copyOf(data.factions().values())) {
            tickFaction(server, data, faction, now);
        }
    }

    private static void tickFaction(MinecraftServer server, FactionSaveData data,
                                    Faction faction, long now) {
        int memberCount = faction.members().size();
        if (memberCount == 0) {
            return;
        }

        FactionWorldData worldData = data.getWorldData(faction.id().value());
        boolean wellFed = worldData != null && isWellFed(server, worldData, memberCount);
        int tax = FactionsWarConfig.TAX_RATE_PERCENT.get();
        boolean atWar = isAtWar(data, faction.id().value());
        Boolean outcome = BattleManager.recentOutcome(faction.id().value(), now);
        boolean recentDefeat = outcome != null && !outcome;
        boolean recentVictory = outcome != null && outcome;

        Map<UUID, Integer> loyalties = new HashMap<>();
        for (UUID member : faction.members()) {
            MemberProfile profile = data.getOrCreateProfile(member, faction.id().value(), now);
            int updated = LoyaltyModel.update(
                    profile.loyalty(), wellFed, tax, atWar, recentDefeat, recentVictory,
                    "unassigned".equals(profile.profession()));
            profile.setLoyalty(updated);
            loyalties.put(member, updated);
        }
        data.setDirty();

        int avg = average(loyalties.values());
        int threshold = FactionsWarConfig.REVOLT_LOYALTY_THRESHOLD.get();
        if (avg < threshold) {
            faction.setUnrestPasses(faction.unrestPasses() + 1);
        } else {
            faction.setUnrestPasses(0);
        }
        if (faction.dynasty().isEmpty()) {
            faction.setDynasty(surnameOf(data, faction.leader()));
        }

        if (UnrestPolicy.revoltWanted(avg, faction.unrestPasses(), threshold,
                FactionsWarConfig.REVOLT_MIN_MEMBERS.get(), memberCount)) {
            List<UUID> seceders = UnrestPolicy.pickSeceders(loyalties, threshold,
                    FactionsWarConfig.REVOLT_MIN_MEMBERS.get());
            faction.setUnrestPasses(0);
            if (seceders != null) {
                revolt(server, data, faction, seceders, now);
            }
        }
    }

    private static boolean isWellFed(MinecraftServer server, FactionWorldData worldData, int members) {
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        int food = 0;
        for (String id : VacancyModel.FOOD_ITEMS) {
            food += counts.getOrDefault(id, 0);
        }
        return food >= members * WELL_FOOD_PER_MEMBER;
    }

    private static boolean isAtWar(FactionSaveData data, String factionId) {
        for (int relation : data.diplomacy().relationsOf(factionId).values()) {
            if (DiplomacyState.of(relation).isAtWar()) {
                return true;
            }
        }
        return false;
    }

    private static int average(java.util.Collection<Integer> values) {
        long sum = 0;
        for (int v : values) {
            sum += v;
        }
        return values.isEmpty() ? 100 : (int) (sum / values.size());
    }

    @Nullable
    private static String surnameOf(FactionSaveData data, @Nullable UUID member) {
        MemberProfile profile = member == null ? null : data.getProfile(member);
        if (profile == null || profile.name().isBlank()) {
            return "";
        }
        String[] parts = profile.name().trim().split("\\s+");
        return parts[parts.length - 1];
    }

    /**
     * Splits the least loyal members into a new splinter state sharing the old
     * capital, with war relations to the mother state (spec 25). Members keep
     * their profiles; loaded entities get the new membership attachment.
     */
    private static void revolt(MinecraftServer server, FactionSaveData data,
                               Faction faction, List<UUID> seceders, long now) {
        String splinterId = uniqueId(data, "rebel_" + faction.id().value());
        if (splinterId == null) {
            return;
        }
        UUID rebelLeader = seceders.get(0);
        Faction rebels = FactionManager.createFaction(
                server,
                new FactionId(splinterId),
                "Rebels of " + faction.name(),
                "Splinter state of " + faction.name(),
                (faction.color() & 0xFFFFFF) ^ 0x505050,
                rebelLeader,
                faction.capitalDimension(),
                faction.capitalPos());
        for (UUID seceder : seceders) {
            if (seceder.equals(rebelLeader)) {
                continue;
            }
            faction.removeMember(seceder);
            rebels.addMember(seceder);
            MemberProfile profile = data.getProfile(seceder);
            if (profile != null) {
                profile.setFactionId(splinterId);
            }
            attachMembership(server, seceder, splinterId);
        }
        attachMembership(server, rebelLeader, splinterId);
        MemberProfile leaderProfile = data.getProfile(rebelLeader);
        if (leaderProfile != null) {
            leaderProfile.setFactionId(splinterId);
        }

        DiplomacyOps.set(data, faction.id().value(), splinterId, -100, now);
        data.addChronicleEvent(new ChronicleEvent(
                now,
                TYPE_SOCIAL,
                "faction.revolt",
                List.of(faction.id().value(), splinterId),
                "seceders " + seceders.size()));
    }

    private static void attachMembership(MinecraftServer server, UUID member, String factionId) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(member);
            if (entity != null) {
                dev.factions.war.member.MembershipAttachments.set(
                        entity, new FactionMembership(factionId));
                return;
            }
        }
    }

    @Nullable
    private static String uniqueId(FactionSaveData data, String base) {
        String normalized = base.toLowerCase().replaceAll("[^a-z0-9_]", "_");
        if (normalized.length() > 40) {
            normalized = normalized.substring(0, 40);
        }
        if (data.getFaction(normalized) == null) {
            return normalized;
        }
        for (int i = 2; i <= 100; i++) {
            String candidate = normalized + "_" + i;
            if (data.getFaction(candidate) == null) {
                return candidate;
            }
        }
        return null;
    }

    /** Heir succession on NPC leader death (spec 21.2, 26). */
    private static void succeed(MinecraftServer server, FactionSaveData data,
                                Faction faction, UUID deadLeader) {
        Map<UUID, Integer> loyaltyOf = new HashMap<>();
        for (UUID member : faction.members()) {
            if (member.equals(deadLeader)) {
                continue;
            }
            MemberProfile profile = data.getProfile(member);
            if (profile != null) {
                loyaltyOf.put(member, profile.loyalty());
            }
        }
        List<UUID> children = familyChildren(data, faction, deadLeader);
        UUID heir = SuccessionPolicy.heir(deadLeader, children, loyaltyOf);
        long now = server.overworld().getGameTime();
        String dynasty = surnameOf(data, deadLeader);
        faction.setDynasty(dynasty);
        faction.setLeader(heir);
        data.addChronicleEvent(new ChronicleEvent(
                now,
                TYPE_SOCIAL,
                "faction.succession",
                List.of(faction.id().value(), heir == null ? "-" : heir.toString()),
                dynasty));
    }

    private static List<UUID> familyChildren(FactionSaveData data, Faction faction, UUID leader) {
        FactionWorldData worldData = data.getWorldData(faction.id().value());
        if (worldData == null) {
            return List.of();
        }
        String familyId = worldData.familyIdOf(leader);
        dev.factions.war.family.Family family = familyId == null ? null : worldData.family(familyId);
        return family == null ? List.of() : new ArrayList<>(family.children());
    }
}
