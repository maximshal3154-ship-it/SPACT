package dev.factions.war.economy;

import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Treasury support (spec 8.4): a treasury is a real vanilla container
 * (chest/barrel/shulker box) registered by world position. There is no numeric
 * mirror of its contents — the manager always reads the actual inventory, so
 * taking items out of the chest is immediately visible to the simulation
 * (spec 8.5, 23.2). Currency accounting is derived, never authoritative.
 */
public final class TreasuryManager {

    private TreasuryManager() {
    }

    public static boolean link(MinecraftServer server, Faction faction,
                               ResourceKey<Level> dimension, BlockPos pos) {
        ServerLevel level = server.getLevel(dimension);
        if (level == null) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container)) {
            return false;
        }
        faction.setTreasury(dimension, pos);
        FactionManager.data(server).addChronicleEvent(new dev.factions.war.chronicle.ChronicleEvent(
                server.overworld().getGameTime(),
                dev.factions.war.chronicle.ChronicleEvent.TYPE_TREASURY,
                "faction.treasury_linked",
                java.util.List.of(faction.id().value()),
                pos.getX() + " " + pos.getY() + " " + pos.getZ()));
        return true;
    }

    public static class Report {
        public final Map<Currency, Integer> itemCounts = new HashMap<>();
        public final Map<Currency, Integer> itemValues = new HashMap<>();
        public long totalGoldMinor = 0;
        public long totalIronMinor = 0;
        public int diamonds = 0;

        public boolean isEmpty() {
            return itemCounts.isEmpty();
        }
    }

    /**
     * Reads the actual container contents and derives currency totals.
     * Returns null if the treasury is missing or unloaded.
     */
    public static Report audit(MinecraftServer server, Faction faction) {
        if (faction.treasuryDimension() == null || faction.treasuryPos() == null) {
            return null;
        }
        ServerLevel level = server.getLevel(faction.treasuryDimension());
        if (level == null) {
            return null;
        }
        if (!level.isLoaded(faction.treasuryPos())) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(faction.treasuryPos());
        if (!(be instanceof RandomizableContainerBlockEntity container)) {
            return null;
        }
        return auditContainer(container);
    }

    public static Report auditContainer(Container container) {
        Report report = new Report();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            Item item = stack.getItem();
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            Currency currency = Currency.byItemId(key.toString()).orElse(null);
            if (currency == null) {
                continue;
            }
            report.itemCounts.merge(currency, stack.getCount(), Integer::sum);
            int value = currency.valueWithMultiplier(
                    currency.scale() == Currency.MetalScale.DIAMOND
                            ? Currency.defaultDiamondMultiplier() : 1.0);
            report.itemValues.merge(currency, value * stack.getCount(), Integer::sum);
            switch (currency.scale()) {
                case GOLD -> report.totalGoldMinor += value * stack.getCount();
                case IRON -> report.totalIronMinor += value * stack.getCount();
                case DIAMOND -> report.diamonds += stack.getCount();
            }
        }
        return report;
    }
}
