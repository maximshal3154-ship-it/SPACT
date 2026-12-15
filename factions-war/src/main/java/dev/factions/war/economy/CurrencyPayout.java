package dev.factions.war.economy;

import dev.factions.war.sim.NpcBrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Pays out an exact amount of minor value from real iron currency items
 * (spec 8.1-8.2): blocks cover full 81s, ingots 9s, nuggets the remainder.
 * No overpay, no money creation — items move out of the given containers.
 */
public final class CurrencyPayout {

    private CurrencyPayout() {
    }

    public static int take(ServerLevel level, List<net.minecraft.core.BlockPos> storages,
                           int needed, List<ItemStack> payment) {
        int taken = 0;
        int[] denominations = {81, 9, 1};
        for (int value : denominations) {
            for (net.minecraft.core.BlockPos pos : storages) {
                if (taken >= needed) {
                    break;
                }
                if (!(level.getBlockEntity(pos) instanceof Container container)) {
                    continue;
                }
                for (int i = 0; i < container.getContainerSize() && taken < needed; i++) {
                    ItemStack stack = container.getItem(i);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    Currency currency = Currency.byItemId(NpcBrain.itemIdOf(stack)).orElse(null);
                    if (currency == null || currency.scale() != Currency.MetalScale.IRON
                            || currency.baseValue() != value) {
                        continue;
                    }
                    int units = Math.min(stack.getCount(),
                            (needed - taken) / value);
                    if (units <= 0) {
                        continue;
                    }
                    payment.add(stack.split(units));
                    if (stack.isEmpty()) {
                        container.setItem(i, ItemStack.EMPTY);
                    }
                    taken += units * value;
                }
                container.setChanged();
            }
        }
        return taken;
    }
}
