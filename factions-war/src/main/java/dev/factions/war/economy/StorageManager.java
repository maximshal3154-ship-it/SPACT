package dev.factions.war.economy;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Faction storages: real vanilla containers registered by position (spec 8.4).
 * All counts are derived by reading actual inventories; withdraw/deposit mutate
 * real containers, so nothing can be duplicated or created from nothing.
 */
public final class StorageManager {

    private StorageManager() {
    }

    public static boolean link(MinecraftServer server, Faction faction,
                               ResourceKey<net.minecraft.world.level.Level> dim, BlockPos pos) {
        ServerLevel level = server.getLevel(dim);
        if (level == null || !(level.getBlockEntity(pos) instanceof Container)) {
            return false;
        }
        FactionManager.data(server).getOrCreateWorldData(faction.id().value()).linkStorage(dim, pos);
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_STORAGE,
                "faction.storage_linked",
                List.of(faction.id().value()),
                pos.getX() + " " + pos.getY() + " " + pos.getZ()));
        return true;
    }

    /** Aggregated item counts across all loaded faction storages (itemId -> count). */
    public static Map<String, Integer> countItems(MinecraftServer server, FactionWorldData worldData) {
        Map<String, Integer> counts = new HashMap<>();
        for (Map.Entry<ResourceKey<net.minecraft.world.level.Level>, java.util.Set<BlockPos>> e
                : worldData.allStorages().entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) {
                continue;
            }
            for (BlockPos pos : e.getValue()) {
                if (!level.isLoaded(pos)) {
                    continue;
                }
                if (level.getBlockEntity(pos) instanceof Container container) {
                    for (int i = 0; i < container.getContainerSize(); i++) {
                        ItemStack stack = container.getItem(i);
                        if (!stack.isEmpty()) {
                            counts.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM
                                    .getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
                        }
                    }
                }
            }
        }
        return counts;
    }

    /** Withdraws up to {@code max} items matching the filter from one specific loaded container. */
    @Nullable
    public static ItemStack withdrawFrom(ServerLevel level, BlockPos pos,
                                         Predicate<ItemStack> filter, int max) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof Container container)) {
            return null;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                ItemStack taken = stack.split(Math.min(max, stack.getCount()));
                if (stack.isEmpty()) {
                    container.setItem(i, ItemStack.EMPTY);
                }
                container.setChanged();
                return taken;
            }
        }
        return null;
    }

    /** Withdraws up to {@code max} items matching the filter from the nearest loaded storage. */
    @Nullable
    public static ItemStack withdraw(MinecraftServer server, FactionWorldData worldData,
                                     ResourceKey<net.minecraft.world.level.Level> dim, BlockPos near,
                                     Predicate<ItemStack> filter, int max) {
        BlockPos bestStorage = worldData.nearestStorage(dim, near);
        if (bestStorage == null) {
            return null;
        }
        ServerLevel level = server.getLevel(dim);
        if (level == null || !level.isLoaded(bestStorage)
                || !(level.getBlockEntity(bestStorage) instanceof Container container)) {
            return null;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                ItemStack taken = stack.split(Math.min(max, stack.getCount()));
                if (stack.isEmpty()) {
                    container.setItem(i, ItemStack.EMPTY);
                }
                container.setChanged();
                return taken;
            }
        }
        return null;
    }

    /** Inserts stacks into the nearest storage; returns items that did not fit. */
    public static List<ItemStack> deposit(MinecraftServer server, FactionWorldData worldData,
                                          ResourceKey<net.minecraft.world.level.Level> dim, BlockPos near,
                                          List<ItemStack> stacks) {
        List<ItemStack> leftovers = new ArrayList<>();
        BlockPos bestStorage = worldData.nearestStorage(dim, near);
        if (bestStorage == null) {
            leftovers.addAll(stacks);
            return leftovers;
        }
        ServerLevel level = server.getLevel(dim);
        if (level == null || !level.isLoaded(bestStorage)
                || !(level.getBlockEntity(bestStorage) instanceof Container container)) {
            leftovers.addAll(stacks);
            return leftovers;
        }
        for (ItemStack stack : stacks) {
            ItemStack remaining = insert(container, stack);
            if (!remaining.isEmpty()) {
                leftovers.add(remaining);
            }
        }
        container.setChanged();
        return leftovers;
    }

    /** Inserts stacks into one specific loaded container; returns items that did not fit. */
    public static List<ItemStack> depositInto(ServerLevel level, BlockPos pos,
                                              List<ItemStack> stacks) {
        List<ItemStack> leftovers = new ArrayList<>();
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof Container container)) {
            leftovers.addAll(stacks);
            return leftovers;
        }
        for (ItemStack stack : stacks) {
            ItemStack remaining = insert(container, stack);
            if (!remaining.isEmpty()) {
                leftovers.add(remaining);
            }
        }
        container.setChanged();
        return leftovers;
    }

    private static ItemStack insert(Container container, ItemStack stack) {
        int max = stack.getMaxStackSize();
        for (int i = 0; i < container.getContainerSize() && !stack.isEmpty(); i++) {
            ItemStack slot = container.getItem(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, stack)) {
                int space = max - slot.getCount();
                if (space > 0) {
                    int moved = Math.min(space, stack.getCount());
                    slot.grow(moved);
                    stack.shrink(moved);
                }
            }
        }
        for (int i = 0; i < container.getContainerSize() && !stack.isEmpty(); i++) {
            if (container.getItem(i).isEmpty()) {
                int moved = Math.min(max, stack.getCount());
                container.setItem(i, stack.split(moved));
            }
        }
        return stack;
    }
}
