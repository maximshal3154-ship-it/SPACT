package dev.factions.war.economy;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.sim.NpcBrain;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Map;

/**
 * Currency exchange at the market (spec 8.2, 9). Gold and iron are separate
 * metal scales; the market converts gold nuggets into iron nuggets at a
 * dynamic rate derived from the real reserves in faction storages: the more
 * gold sits in the market, the cheaper gold buys. Every conversion moves real
 * items: the seller's gold nuggets are deposited into the market chest and the
 * iron nuggets paid out come from the same chest — no money is created
 * (spec 8.5). Diamonds stay a separate market-driven asset.
 */
public final class ExchangeManager {

    private static final String GOLD_NUGGET = "minecraft:gold_nugget";
    private static final String IRON_NUGGET = "minecraft:iron_nugget";

    private ExchangeManager() {
    }

    /** Minor-unit reserves (nugget equivalents) in storages: {gold, iron}. */
    public static long[] reserves(MinecraftServer server, FactionWorldData worldData) {
        long gold = 0;
        long iron = 0;
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            Currency c = Currency.byItemId(e.getKey()).orElse(null);
            if (c == null) {
                continue;
            }
            if (c.scale() == Currency.MetalScale.GOLD) {
                gold += (long) c.baseValue() * e.getValue();
            } else if (c.scale() == Currency.MetalScale.IRON) {
                iron += (long) c.baseValue() * e.getValue();
            }
        }
        return new long[]{gold, iron};
    }

    /**
     * Iron nuggets paid per one gold nugget. Pure logic (unit-tested): base
     * rate at balanced reserves, up to 9 when gold is scarce, down to 1 when
     * gold floods the market.
     */
    public static int rate(long goldMinor, long ironMinor, int baseRate) {
        double smooth = 729.0;
        double raw = baseRate * (ironMinor + smooth) / (goldMinor + smooth);
        return (int) Math.round(Math.max(1, Math.min(9, raw)));
    }

    public static int currentRate(MinecraftServer server, FactionWorldData worldData) {
        long[] r = reserves(server, worldData);
        return rate(r[0], r[1], dev.factions.war.config.FactionsWarConfig.EXCHANGE_BASE_RATE.get());
    }

    /**
     * The NPC tops up their iron-nugget pocket with gold nuggets via the
     * market. Returns true when the trade happened (real items both ways).
     */
    public static boolean exchangeForIron(MinecraftServer server, ServerLevel level, Mob mob,
                                          NpcBrain brain, FactionWorldData worldData,
                                          int ironNeeded) {
        if (ironNeeded <= 0) {
            return false;
        }
        int rate = currentRate(server, worldData);
        int goldNeeded = (ironNeeded + rate - 1) / rate;
        int goldHave = brain.countCarried(GOLD_NUGGET);
        if (goldHave <= 0) {
            return false;
        }
        int goldToSpend = Math.min(goldHave, goldNeeded);
        int ironToReceive = rate * goldToSpend;
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        if (counts.getOrDefault(IRON_NUGGET, 0) < ironToReceive) {
            return false;
        }
        java.util.List<ItemStack> gold = brain.takeCarriedByItem(GOLD_NUGGET, goldToSpend);
        if (gold.isEmpty()) {
            return false;
        }
        java.util.List<ItemStack> leftover = StorageManager.deposit(server, worldData,
                level.dimension(), mob.blockPosition(), gold);
        if (!leftover.isEmpty()) {
            brain.carried().addAll(leftover);
            return false;
        }
        int received = 0;
        while (received < ironToReceive) {
            ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                    mob.blockPosition(),
                    s -> dev.factions.war.sim.NpcBrain.itemIdOf(s).equals(IRON_NUGGET),
                    ironToReceive - received);
            if (taken == null || taken.isEmpty()) {
                break;
            }
            brain.carried().add(taken);
            received += taken.getCount();
        }
        return received > 0;
    }
}
