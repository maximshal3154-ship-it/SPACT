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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Payday (spec 8.3): money moves only between real containers and NPC cargo.
 * Salaried jobs (miner, lumberjack) earn a fixed wage scaled by their danger
 * multiplier. Producers (farmers) earn from sales: currency paid for food in
 * the market accumulates and is split between them on payday. Business owners
 * withdraw the earnings that accumulated in their own shop chest. An empty
 * market pays nothing — no money is created from nothing (spec 8.5).
 */
public final class WageManager {

    private WageManager() {
    }

    private static long lastPaidDay = -1;

    /**
     * Runs one payday attempt. Returns true when wages were actually paid.
     * Evening mode (default): wages are paid once per day inside the
     * wageEveningTicks window. Interval mode (wageEveningTicks < 0) keeps the
     * legacy cadence for tests.
     */
    public static boolean tick(MinecraftServer server) {
        if (!FactionsWarConfig.WAGES_ENABLED.get()) {
            return false;
        }
        int evening = FactionsWarConfig.WAGE_EVENING_TICKS.get();
        if (evening >= 0) {
            long dayTime = server.overworld().getDayTime();
            long day = dayTime / 24000;
            long tod = dayTime % 24000;
            if (tod < evening || tod >= evening + 1500 || lastPaidDay == day) {
                return false;
            }
            lastPaidDay = day;
        }
        String wageItemId = FactionsWarConfig.WAGE_ITEM.get();
        ResourceLocation wageId;
        try {
            wageId = ResourceLocation.parse(wageItemId);
        } catch (Exception ex) {
            return false;
        }
        if (!BuiltInRegistries.ITEM.keySet().contains(wageId)) {
            return false;
        }
        Predicate<ItemStack> wageFilter = s -> BuiltInRegistries.ITEM
                .getKey(s.getItem()).toString().equals(wageItemId);
        int baseWage = FactionsWarConfig.WAGE_COUNT.get();

        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            payFaction(server, data, faction, wageFilter, baseWage);
        }
        return true;
    }

    private static void payFaction(MinecraftServer server, FactionSaveData data, Faction faction,
                                   Predicate<ItemStack> wageFilter, int baseWage) {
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

        List<UUID> producers = new ArrayList<>();
        for (UUID member : faction.members()) {
            if (server.getPlayerList().getPlayer(member) != null) {
                continue;
            }
            MemberProfile profile = data.getProfile(member);
            if (profile == null) {
                continue;
            }
            JobType job = JobType.parse(profile.profession());
            if (job == JobType.UNASSIGNED) {
                continue;
            }
            dev.factions.war.sim.NpcBrain brain = BrainManager.brainOf(member);
            if (brain == null) {
                continue;
            }
            if (job.isProducer()) {
                producers.add(member);
                continue;
            }
            int wage = baseWage * job.wageMultiplier();
            if (wage <= 0) {
                continue;
            }
            int paid = 0;
            while (paid < wage) {
                ItemStack taken = StorageManager.withdraw(server, worldData,
                        anchor.getKey(), anchor.getValue(), wageFilter, wage - paid);
                if (taken == null || taken.isEmpty()) {
                    break;
                }
                brain.carried().add(taken);
                paid += taken.getCount();
            }
            if (paid > 0) {
                collectTax(server, data, faction, level, worldData, brain,
                        wageFilter, paid, anchor.getValue());
            }
        }

        payProducers(server, data, faction, worldData, anchor, wageFilter, producers);
        payBusinessOwners(server, data, faction, level, worldData, wageFilter,
                anchor.getValue());
    }

    /** Producers split the market revenue accumulated from food sales. */
    private static void payProducers(MinecraftServer server, FactionSaveData data, Faction faction,
                                     FactionWorldData worldData,
                                     Map.Entry<ResourceKey<Level>, BlockPos> anchor,
                                     Predicate<ItemStack> wageFilter, List<UUID> producers) {
        int pending = worldData.pendingProducerPay();
        if (pending <= 0 || producers.isEmpty()) {
            return;
        }
        int share = pending / producers.size();
        if (share <= 0) {
            return;
        }
        int totalPaid = 0;
        for (UUID producer : producers) {
            dev.factions.war.sim.NpcBrain brain = BrainManager.brainOf(producer);
            if (brain == null) {
                continue;
            }
            int paid = 0;
            while (paid < share) {
                ItemStack taken = StorageManager.withdraw(server, worldData,
                        anchor.getKey(), anchor.getValue(), wageFilter, share - paid);
                if (taken == null || taken.isEmpty()) {
                    break;
                }
                brain.carried().add(taken);
                paid += taken.getCount();
            }
            if (paid > 0) {
                collectTax(server, data, faction, server.getLevel(anchor.getKey()),
                        worldData, brain, wageFilter, paid, anchor.getValue());
            }
            totalPaid += paid;
        }
        worldData.setPendingProducerPay(pending - totalPaid);
    }

    /** Business owners take the currency that customers paid into their shop. */
    private static void payBusinessOwners(MinecraftServer server, FactionSaveData data,
                                          Faction faction, ServerLevel anchorLevel,
                                          FactionWorldData worldData,
                                          Predicate<ItemStack> wageFilter,
                                          BlockPos taxFallbackPos) {
        int limit = FactionsWarConfig.BUSINESS_PAYDAY_LIMIT.get();
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, UUID>> e
                : worldData.businessOwnersByDim().entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) {
                continue;
            }
            for (Map.Entry<BlockPos, UUID> shop : e.getValue().entrySet()) {
                if (!level.isLoaded(shop.getKey())) {
                    continue;
                }
                dev.factions.war.sim.NpcBrain brain = BrainManager.brainOf(shop.getValue());
                if (brain == null) {
                    continue;
                }
                int paid = 0;
                while (paid < limit) {
                    ItemStack taken = StorageManager.withdrawFrom(level, shop.getKey(),
                            wageFilter, limit - paid);
                    if (taken == null || taken.isEmpty()) {
                        break;
                    }
                    brain.carried().add(taken);
                    paid += taken.getCount();
                }
                if (paid > 0) {
                    collectTax(server, data, faction, level, worldData, brain,
                            wageFilter, paid, taxFallbackPos);
                }
            }
        }
    }

    /**
     * Taxes (spec 8.3): a percent of every payday (wages, producer revenue,
     * business revenue) is moved as real items from the earner's pocket into
     * the faction treasury container (or the market storage when no treasury
     * is linked). Pure physical transfer.
     */
    private static void collectTax(MinecraftServer server, FactionSaveData data, Faction faction,
                                   ServerLevel level, FactionWorldData worldData,
                                   dev.factions.war.sim.NpcBrain brain,
                                   Predicate<ItemStack> wageFilter, int gross,
                                   BlockPos taxFallbackPos) {
        int percent = FactionsWarConfig.TAX_RATE_PERCENT.get();
        int tax = gross * percent / 100;
        if (tax <= 0 || level == null) {
            return;
        }
        java.util.List<ItemStack> taken = brain.takeCarriedByFilter(wageFilter, tax);
        if (taken.isEmpty()) {
            return;
        }
        java.util.List<ItemStack> leftovers;
        if (faction.treasuryDimension() != null && faction.treasuryPos() != null
                && faction.treasuryDimension().equals(level.dimension())) {
            leftovers = StorageManager.depositInto(level, faction.treasuryPos(), taken);
        } else {
            leftovers = StorageManager.deposit(server, worldData, level.dimension(),
                    taxFallbackPos, taken);
        }
        if (!leftovers.isEmpty()) {
            brain.carried().addAll(leftovers);
        }
    }
}
