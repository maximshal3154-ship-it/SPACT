package dev.factions.war.economy;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.JobType;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.population.PopulationManager;
import dev.factions.war.sim.BrainManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Wage payouts (spec 8.3, stage 6): working NPCs are paid real vanilla currency
 * items withdrawn from a loaded faction storage (the market/treasury chest).
 * Wages land in the NPC's carried rucksack (runtime cargo). No money is ever
 * created from nothing: an empty market pays no wages (spec 8.5).
 */
public final class WageManager {

    private WageManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.WAGES_ENABLED.get()) {
            return;
        }
        String wageItemId = FactionsWarConfig.WAGE_ITEM.get();
        ResourceLocation wageId;
        try {
            wageId = ResourceLocation.parse(wageItemId);
        } catch (Exception ex) {
            return;
        }
        if (!BuiltInRegistries.ITEM.keySet().contains(wageId)) {
            return;
        }
        Predicate<ItemStack> wageFilter = s -> BuiltInRegistries.ITEM
                .getKey(s.getItem()).toString().equals(wageItemId);
        int count = FactionsWarConfig.WAGE_COUNT.get();

        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            payFaction(server, data, faction, wageFilter, count);
        }
    }

    private static void payFaction(MinecraftServer server, FactionSaveData data, Faction faction,
                                   Predicate<ItemStack> wageFilter, int count) {
        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
        Map.Entry<ResourceKey<Level>, BlockPos> anchor =
                PopulationManager.findLoadedStorage(server, worldData);
        if (anchor == null) {
            return;
        }
        ServerLevel level = server.getLevel(anchor.getKey());
        if (level == null) {
            return;
        }
        for (UUID member : faction.members()) {
            if (server.getPlayerList().getPlayer(member) != null) {
                continue;
            }
            MemberProfile profile = data.getProfile(member);
            if (profile == null || JobType.parse(profile.profession()) == JobType.UNASSIGNED) {
                continue;
            }
            dev.factions.war.sim.NpcBrain brain = BrainManager.brainOf(member);
            if (brain == null) {
                continue;
            }
            ItemStack paid = StorageManager.withdraw(server, worldData,
                    anchor.getKey(), anchor.getValue(), wageFilter, count);
            if (paid == null || paid.isEmpty()) {
                continue;
            }
            brain.carried().add(paid);
        }
    }
}
