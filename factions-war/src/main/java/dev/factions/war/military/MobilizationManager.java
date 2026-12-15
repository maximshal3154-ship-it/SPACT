package dev.factions.war.military;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.sim.BrainManager;
import dev.factions.war.sim.NpcBrain;
import dev.factions.war.trade.Caravan;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Militia mobilization (spec 17.1, 18): during a war eligible members take
 * real weapons out of faction storages into their hands and become soldiers
 * or archers; when peace returns, weapons go back to the storages and prior
 * professions are restored. Nothing is created - equipment comes from stock.
 */
public final class MobilizationManager {

    private MobilizationManager() {
    }

    /** Periodic pass (throttled by BrainManager): draft in war, release in peace. */
    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.MOBILIZATION_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        List<Faction> factions = new ArrayList<>(data.factions().values());
        factions.sort(java.util.Comparator.comparing(f -> f.id().value()));
        for (Faction faction : factions) {
            FactionWorldData worldData = data.getWorldData(faction.id().value());
            if (worldData == null || !faction.governanceMode().councilAllowed()) {
                continue;
            }
            if (atWar(data, faction.id().value())) {
                mobilizeOnce(server, faction);
            } else if (!worldData.militia().isEmpty()) {
                demobilize(server, faction);
            }
        }
    }

    /** Drafts members up to the percent target while real weapons last. */
    public static int mobilizeOnce(MinecraftServer server, Faction faction) {
        if (!FactionsWarConfig.MOBILIZATION_ENABLED.get()) {
            return 0;
        }
        FactionSaveData data = FactionSaveData.get(server);
        String factionId = faction.id().value();
        FactionWorldData worldData = data.getOrCreateWorldData(factionId);
        int target = MobilizationPlanner.targetSize(faction.members().size(),
                FactionsWarConfig.MOBILIZE_PERCENT.get());
        if (worldData.militia().size() >= target) {
            return 0;
        }
        ServerLevel overworld = server.overworld();
        ResourceKey<Level> dim = overworld.dimension();
        if (worldData.storagesIn(dim).isEmpty()) {
            return 0;
        }
        long now = overworld.getGameTime();
        List<UUID> candidates = new ArrayList<>(faction.members());
        Collections.sort(candidates);
        int raised = 0;
        for (UUID memberId : candidates) {
            if (worldData.militia().size() >= target) {
                break;
            }
            if (worldData.militiaOf(memberId) != null) {
                continue;
            }
            if (!MobilizationPlanner.eligible(mobIsBaby(server, memberId),
                    memberId.equals(faction.leader()), isCaravanCarrier(worldData, memberId))) {
                continue;
            }
            MemberProfile profile = data.getProfile(memberId);
            Mob mob = findMember(server, memberId);
            NpcBrain brain = BrainManager.brainOf(memberId);
            if (profile == null || mob == null || brain == null
                    || !mob.level().dimension().equals(dim)) {
                continue;
            }
            Map<String, Integer> counts = StorageManager.countItems(server, worldData);
            MobilizationPlanner.Plan plan = MobilizationPlanner.plan(
                    hasSword(counts), counts.getOrDefault("minecraft:bow", 0) > 0,
                    counts.getOrDefault("minecraft:arrow", 0) > 0);
            if (plan == null) {
                break;
            }
            BlockPos near = mob.blockPosition();
            String prior = profile.profession();
            if ("soldier".equals(plan.klass())) {
                ItemStack sword = StorageManager.withdraw(server, worldData, dim, near,
                        s -> NpcBrain.itemIdOf(s).endsWith("_sword"), 1);
                if (sword == null) {
                    break;
                }
                brain.carried().add(sword);
            } else {
                ItemStack bow = StorageManager.withdraw(server, worldData, dim, near,
                        s -> NpcBrain.itemIdOf(s).equals("minecraft:bow"), 1);
                if (bow == null) {
                    break;
                }
                List<ItemStack> arrows = takeArrows(server, worldData, dim, near, plan.arrows());
                if (arrows.isEmpty()) {
                    StorageManager.deposit(server, worldData, dim, near, List.of(bow));
                    break;
                }
                brain.carried().add(bow);
                brain.carried().addAll(arrows);
            }
            profile.setProfession(plan.klass());
            worldData.addMilitia(new MilitiaMember(memberId, prior, plan.klass()));
            data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_MILITARY,
                    "faction.mobilized", List.of(factionId), plan.klass()));
            raised++;
        }
        return raised;
    }

    /** Returns every weapon to the storages and restores prior professions. */
    public static int demobilize(MinecraftServer server, Faction faction) {
        FactionSaveData data = FactionSaveData.get(server);
        String factionId = faction.id().value();
        FactionWorldData worldData = data.getOrCreateWorldData(factionId);
        ServerLevel overworld = server.overworld();
        ResourceKey<Level> dim = overworld.dimension();
        long now = overworld.getGameTime();
        int released = 0;
        for (MilitiaMember member : new ArrayList<>(worldData.militia())) {
            MemberProfile profile = data.getProfile(member.uuid());
            if (profile != null) {
                profile.setProfession(member.priorProfession());
            }
            Mob mob = findMember(server, member.uuid());
            NpcBrain brain = BrainManager.brainOf(member.uuid());
            if (mob != null && brain != null && mob.level().dimension().equals(dim)) {
                List<ItemStack> weapons = brain.takeCarriedByFilter(
                        MobilizationManager::isWeapon, Integer.MAX_VALUE);
                if (!weapons.isEmpty()) {
                    BlockPos near = worldData.nearestStorage(dim, mob.blockPosition());
                    if (near == null) {
                        near = mob.blockPosition();
                    }
                    List<ItemStack> leftovers = StorageManager.deposit(
                            server, worldData, dim, near, weapons);
                    if (!leftovers.isEmpty()) {
                        dev.factions.war.work.GatherSession.dropCarried(overworld, mob, leftovers);
                    }
                }
            }
            worldData.removeMilitia(member);
            data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_MILITARY,
                    "faction.demobilized", List.of(factionId),
                    member.klass() + " -> " + member.priorProfession()));
            released++;
        }
        return released;
    }

    private static boolean isWeapon(ItemStack stack) {
        String id = NpcBrain.itemIdOf(stack);
        return id.endsWith("_sword") || id.equals("minecraft:bow")
                || id.equals("minecraft:arrow") || id.equals("minecraft:shield");
    }

    private static boolean hasSword(Map<String, Integer> counts) {
        for (String id : counts.keySet()) {
            if (id.endsWith("_sword") && counts.get(id) > 0) {
                return true;
            }
        }
        return false;
    }

    private static List<ItemStack> takeArrows(MinecraftServer server, FactionWorldData worldData,
                                              ResourceKey<Level> dim, BlockPos near, int count) {
        List<ItemStack> out = new ArrayList<>();
        int need = count;
        while (need > 0) {
            ItemStack arrows = StorageManager.withdraw(server, worldData, dim, near,
                    s -> NpcBrain.itemIdOf(s).equals("minecraft:arrow"), need);
            if (arrows == null) {
                break;
            }
            need -= arrows.getCount();
            out.add(arrows);
        }
        return out;
    }

    private static boolean mobIsBaby(MinecraftServer server, UUID memberId) {
        Mob mob = findMember(server, memberId);
        return mob != null && mob.isBaby();
    }

    private static boolean isCaravanCarrier(FactionWorldData worldData, UUID memberId) {
        Caravan caravan = worldData.caravanOfCarrier(memberId);
        return caravan != null && caravan.active();
    }

    private static boolean atWar(FactionSaveData data, String factionId) {
        for (Faction other : data.factions().values()) {
            String otherId = other.id().value();
            if (!otherId.equals(factionId)
                    && data.diplomacy().state(factionId, otherId) == DiplomacyState.WAR) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Mob findMember(MinecraftServer server, UUID uuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(uuid);
            if (entity instanceof Mob mob && mob.isAlive() && !mob.isRemoved()) {
                return mob;
            }
        }
        return null;
    }
}
