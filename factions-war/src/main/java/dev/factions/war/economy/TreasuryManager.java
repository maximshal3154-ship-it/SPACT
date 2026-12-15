package dev.factions.war.economy;

import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

    /**
     * King treasury access (spec 23.2): moves up to {@code count} real items
     * with the given registry id out of the treasury container into the
     * player's inventory. Nothing is mirrored — once the items leave the
     * chest, the simulation sees fewer items immediately.
     */
    public static int withdraw(MinecraftServer server, Faction faction,
                               String itemId, int count, ServerPlayer player) {
        if (faction.treasuryDimension() == null || faction.treasuryPos() == null) {
            return -1;
        }
        ServerLevel level = server.getLevel(faction.treasuryDimension());
        if (level == null || !level.isLoaded(faction.treasuryPos())) {
            return -1;
        }
        if (!(level.getBlockEntity(faction.treasuryPos()) instanceof RandomizableContainerBlockEntity container)) {
            return -1;
        }
        int moved = 0;
        for (int i = 0; i < container.getContainerSize() && moved < count; i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()
                    || !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(itemId)) {
                continue;
            }
            int take = Math.min(stack.getCount(), count - moved);
            ItemStack out = stack.copy();
            out.setCount(take);
            if (!player.getInventory().add(out)) {
                player.drop(out, false);
            }
            stack.shrink(take);
            container.setItem(i, stack);
            moved += take;
        }
        if (moved > 0) {
            container.setChanged();
        }
        return moved;
    }

    /**
     * Moves all currency items from the player's inventory into the real
     * treasury container. Returns the number of items deposited, or -1 when
     * the treasury is unavailable.
     */
    public static int deposit(MinecraftServer server, Faction faction, ServerPlayer player) {
        if (faction.treasuryDimension() == null || faction.treasuryPos() == null) {
            return -1;
        }
        ServerLevel level = server.getLevel(faction.treasuryDimension());
        if (level == null || !level.isLoaded(faction.treasuryPos())) {
            return -1;
        }
        if (!(level.getBlockEntity(faction.treasuryPos()) instanceof RandomizableContainerBlockEntity container)) {
            return -1;
        }
        net.minecraft.world.entity.player.Inventory inv = player.getInventory();
        int deposited = 0;
        for (int i = inv.getContainerSize() - 1; i >= 0; i--) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (Currency.byItemId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()).isEmpty()) {
                continue;
            }
            for (int s = 0; s < container.getContainerSize() && !stack.isEmpty(); s++) {
                ItemStack in = container.getItem(s);
                if (!in.isEmpty() && ItemStack.isSameItemSameComponents(stack, in)
                        && in.getCount() < in.getMaxStackSize()) {
                    int canAdd = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                    in.grow(canAdd);
                    container.setItem(s, in);
                    stack.shrink(canAdd);
                    deposited += canAdd;
                }
            }
            for (int s = 0; s < container.getContainerSize() && !stack.isEmpty(); s++) {
                if (container.getItem(s).isEmpty()) {
                    container.setItem(s, stack.copy());
                    deposited += stack.getCount();
                    stack.setCount(0);
                }
            }
            inv.setItem(i, stack);
        }
        if (deposited > 0) {
            container.setChanged();
        }
        return deposited;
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
