package dev.factions.war.work;

import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.StructureScanner;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.sim.NpcBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Smith work (spec 6, 7.4): the smith takes raw ore chunks from faction
 * storage, smelts them in a real vanilla furnace (real fuel, real smelting
 * time, real furnace inventory) and delivers the ingots back to storage.
 * Nothing is generated: the furnace does the actual smelting and the smith
 * only moves items. Ingots of precious metals become currency material
 * (craftable into nuggets, spec 8.1).
 */
public class SmeltSession implements WorkSession {

    public enum Phase { FIND_FURNACE, TAKE, GO, INSERT, WAIT, COLLECT, DELIVER, IDLE }

    private static final List<String> RAW_ORDER = List.of(
            "minecraft:raw_iron", "minecraft:raw_gold", "minecraft:raw_copper");

    private Phase phase = Phase.FIND_FURNACE;
    @Nullable
    private BlockPos furnace;
    private int scanBudget;
    private int scanIndex;
    private int progress;
    private int idleTicks;
    private int stuckTicks;
    private boolean waitingForOutput;

    @Override
    public String phaseDebug() {
        return phase.toString();
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return furnace;
    }

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        switch (phase) {
            case FIND_FURNACE -> doFindFurnace(level, mob, worldData);
            case TAKE -> doTake(server, level, mob, carried, worldData);
            case GO -> doGo(mob);
            case INSERT -> doInsert(level, mob, carried);
            case WAIT -> doWait(level, mob);
            case COLLECT -> doCollect(level, mob, carried);
            case DELIVER -> doDeliver(server, level, mob, carried, worldData);
            case IDLE -> doIdle(mob);
        }
    }

    // --- FIND_FURNACE -------------------------------------------------------

    private void doFindFurnace(ServerLevel level, Mob mob, FactionWorldData worldData) {
        if (furnace != null && isFurnace(level, furnace)) {
            phase = Phase.TAKE;
            return;
        }
        BlockPos registered = StructureScanner.nearest(level, worldData, mob.blockPosition(),
                32.0 * 32.0, StructureScanner.FURNACE, StructureScanner.SMOKER,
                StructureScanner.BLAST_FURNACE);
        if (registered != null) {
            furnace = registered;
            phase = Phase.TAKE;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            phase = Phase.IDLE;
            return;
        }
        scanBudget = 512;
        BlockPos center = storage;
        int r = 16;
        while (scanBudget-- > 0 && scanIndex < (2 * r + 1) * (2 * r + 1) * 3) {
            int y = scanIndex % 3 - 1;
            int rest = scanIndex / 3;
            int x = rest % (2 * r + 1) - r;
            int z = rest / (2 * r + 1) - r;
            scanIndex++;
            BlockPos pos = center.offset(x, y, z);
            if (!level.isLoaded(pos)) {
                continue;
            }
            if (isFurnace(level, pos)) {
                furnace = pos.immutable();
                scanIndex = 0;
                phase = Phase.TAKE;
                return;
            }
        }
        if (scanIndex >= (2 * r + 1) * (2 * r + 1) * 3) {
            scanIndex = 0;
            phase = Phase.IDLE;
        }
    }

    private static boolean isFurnace(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return (state.getBlock() instanceof net.minecraft.world.level.block.FurnaceBlock
                || state.is(net.minecraft.world.level.block.Blocks.SMOKER)
                || state.is(net.minecraft.world.level.block.Blocks.BLAST_FURNACE))
                && level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity;
    }

    // --- TAKE ---------------------------------------------------------------

    private void doTake(MinecraftServer server, ServerLevel level, Mob mob,
                        List<ItemStack> carried, FactionWorldData worldData) {
        int raw = 0;
        for (ItemStack s : carried) {
            if (RAW_ORDER.contains(NpcBrain.itemIdOf(s))) {
                raw += s.getCount();
            }
        }
        if (raw < 8) {
            for (String id : RAW_ORDER) {
                if (raw >= 8) {
                    break;
                }
                ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                        mob.blockPosition(), s -> NpcBrain.itemIdOf(s).equals(id),
                        8 - raw);
                if (taken != null) {
                    carried.add(taken);
                    raw += taken.getCount();
                }
            }
        }
        if (raw == 0) {
            phase = Phase.IDLE;
            return;
        }
        if (!hasFuel(carried)) {
            ItemStack coal = StorageManager.withdraw(server, worldData, level.dimension(),
                    mob.blockPosition(), s -> s.is(Items.COAL), 1);
            if (coal != null) {
                carried.add(coal);
            } else {
                ItemStack planks = StorageManager.withdraw(server, worldData, level.dimension(),
                        mob.blockPosition(), s -> s.getItem().toString().endsWith("_planks"),
                        2 * raw);
                if (planks != null) {
                    carried.add(planks);
                }
            }
        }
        phase = Phase.GO;
    }

    private static boolean hasFuel(List<ItemStack> carried) {
        for (ItemStack s : carried) {
            if (s.is(Items.COAL) || s.getItem().toString().endsWith("_planks")) {
                return true;
            }
        }
        return false;
    }

    // --- GO / INSERT / WAIT / COLLECT ----------------------------------------

    private void doGo(Mob mob) {
        if (furnace == null) {
            phase = Phase.FIND_FURNACE;
            return;
        }
        double distSq = furnace.distSqr(mob.blockPosition());
        if (distSq <= 9.0) {
            mob.getNavigation().stop();
            phase = Phase.INSERT;
            return;
        }
        mob.getNavigation().moveTo(furnace.getX() + 0.5, furnace.getY() + 0.5,
                furnace.getZ() + 0.5, 1.1);
        if (mob.getNavigation().isDone() && ++stuckTicks >= 6) {
            stuckTicks = 0;
            phase = Phase.IDLE;
        }
    }

    private void doInsert(ServerLevel level, Mob mob, List<ItemStack> carried) {
        if (furnace == null || !(level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity furnaceBe)) {
            furnace = null;
            phase = Phase.FIND_FURNACE;
            return;
        }
        if (!furnaceBe.getItem(0).isEmpty() && !isRawMetal(furnaceBe.getItem(0))) {
            waitingForOutput = true;
            phase = Phase.WAIT;
            return;
        }
        int inserted = 0;
        while (inserted < 8) {
            ItemStack raw = takeCarriedRaw(carried);
            if (raw == null) {
                break;
            }
            ItemStack slot = furnaceBe.getItem(0);
            if (slot.isEmpty()) {
                furnaceBe.setItem(0, raw);
            } else if (NpcBrain.itemIdOf(slot).equals(NpcBrain.itemIdOf(raw))) {
                int space = slot.getMaxStackSize() - slot.getCount();
                int move = Math.min(space, raw.getCount());
                slot.grow(move);
                raw.shrink(move);
                if (!raw.isEmpty()) {
                    carried.add(raw);
                }
            } else {
                carried.add(raw);
                break;
            }
            inserted++;
        }
        if (furnaceBe.getItem(1).isEmpty() || isFuelItem(furnaceBe.getItem(1))) {
            ItemStack fuel = takeCarriedFuel(carried);
            if (fuel != null) {
                ItemStack slot = furnaceBe.getItem(1);
                if (slot.isEmpty()) {
                    furnaceBe.setItem(1, fuel);
                } else {
                    int space = slot.getMaxStackSize() - slot.getCount();
                    int move = Math.min(space, fuel.getCount());
                    slot.grow(move);
                    fuel.shrink(move);
                    if (!fuel.isEmpty()) {
                        carried.add(fuel);
                    }
                }
            }
        }
        furnaceBe.setChanged();
        waitingForOutput = inserted > 0 || !furnaceBe.getItem(2).isEmpty();
        progress = 0;
        phase = waitingForOutput ? Phase.WAIT : Phase.DELIVER;
    }

    private void doWait(ServerLevel level, Mob mob) {
        if (furnace == null || !(level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity furnaceBe)) {
            furnace = null;
            phase = Phase.FIND_FURNACE;
            return;
        }
        if (!furnaceBe.getItem(2).isEmpty()) {
            phase = Phase.COLLECT;
            return;
        }
        if (++progress > 2400) {
            progress = 0;
            phase = Phase.COLLECT;
        }
    }

    private void doCollect(ServerLevel level, Mob mob, List<ItemStack> carried) {
        if (furnace == null || !(level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity furnaceBe)) {
            furnace = null;
            phase = Phase.FIND_FURNACE;
            return;
        }
        ItemStack result = furnaceBe.getItem(2);
        if (!result.isEmpty()) {
            carried.add(result.copy());
            furnaceBe.setItem(2, ItemStack.EMPTY);
        }
        furnaceBe.setChanged();
        waitingForOutput = false;
        phase = Phase.DELIVER;
    }

    private void doDeliver(MinecraftServer server, ServerLevel level, Mob mob,
                           List<ItemStack> carried, FactionWorldData worldData) {
        boolean hasGoods = carried.stream().anyMatch(s -> !GatherSession.isCurrency(s));
        if (!hasGoods) {
            phase = Phase.FIND_FURNACE;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            GatherSession.dropGoods(level, mob, carried);
            phase = Phase.IDLE;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(), storage.getZ() + 0.5, 1.1);
            if (++stuckTicks >= 8) {
                stuckTicks = 0;
                GatherSession.dropGoods(level, mob, carried);
                phase = Phase.IDLE;
            }
            return;
        }
        stuckTicks = 0;
        GatherSession.deliverCarried(server, level, mob, carried, worldData);
        phase = Phase.FIND_FURNACE;
    }

    private void doIdle(Mob mob) {
        if (++idleTicks >= 20) {
            idleTicks = 0;
            phase = Phase.FIND_FURNACE;
        }
    }

    // --- item helpers --------------------------------------------------------

    private static boolean isRawMetal(ItemStack stack) {
        return RAW_ORDER.contains(NpcBrain.itemIdOf(stack));
    }

    private static boolean isFuelItem(ItemStack stack) {
        return stack.is(Items.COAL) || stack.getItem().toString().endsWith("_planks");
    }

    @Nullable
    private static ItemStack takeCarriedRaw(List<ItemStack> carried) {
        for (int i = 0; i < carried.size(); i++) {
            ItemStack s = carried.get(i);
            if (isRawMetal(s)) {
                return carried.remove(i);
            }
        }
        return null;
    }

    @Nullable
    private static ItemStack takeCarriedFuel(List<ItemStack> carried) {
        for (int i = 0; i < carried.size(); i++) {
            ItemStack s = carried.get(i);
            if (isFuelItem(s)) {
                ItemStack out = s.split(s.is(Items.COAL) ? 1 : Math.min(2, s.getCount()));
                if (s.isEmpty()) {
                    carried.remove(i);
                }
                return out;
            }
        }
        return null;
    }

}
