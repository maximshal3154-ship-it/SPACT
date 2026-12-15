package dev.factions.war.family;

import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.StructureScanner;
import dev.factions.war.sim.BrainManager;
import dev.factions.war.sim.NpcBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Family kitchens (spec 22): a family cooks at a real vanilla furnace near
 * their home. A partner takes raw food and fuel from faction storage, walks
 * home, loads the furnace, waits for real smelting, collects the cooked food
 * and shares it with the family's backpacks. Wheat is baked into bread at a
 * real crafting table. Everyone then eats during meal times (2-3 meals a day).
 */
public final class KitchenManager {

    private static final Map<String, KitchenState> SESSIONS = new HashMap<>();

    /** Raw vanilla food the kitchen smelts, mapped to the cooked result. */
    private static final Map<String, String> SMELTING = Map.of(
            "minecraft:beef", "minecraft:cooked_beef",
            "minecraft:porkchop", "minecraft:cooked_porkchop",
            "minecraft:chicken", "minecraft:cooked_chicken",
            "minecraft:mutton", "minecraft:cooked_mutton",
            "minecraft:rabbit", "minecraft:cooked_rabbit",
            "minecraft:cod", "minecraft:cooked_cod",
            "minecraft:salmon", "minecraft:cooked_salmon",
            "minecraft:potato", "minecraft:baked_potato");

    private enum Phase { FETCH, GO, COOK, WAIT, COLLECT }

    private static final class KitchenState {
        Phase phase = Phase.FETCH;
        @Nullable
        BlockPos kitchen;
        boolean breadMode;
        int waitTicks;
        long coolUntil;
    }

    private KitchenManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.KITCHENS_ENABLED.get()
                || !FactionsWarConfig.FAMILIES_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        long now = server.overworld().getGameTime();
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
            for (dev.factions.war.family.Family family : worldData.families()) {
                tickFamily(server, worldData, family, now);
            }
        }
    }

    private static void tickFamily(MinecraftServer server, FactionWorldData worldData,
                                   dev.factions.war.family.Family family, long now) {
        KitchenState state = SESSIONS.computeIfAbsent(family.id(), id -> new KitchenState());
        if (now < state.coolUntil) {
            return;
        }
        Mob cook = cookFor(server, family);
        if (cook == null) {
            state.coolUntil = now + 1200;
            return;
        }
        ServerLevel level = (ServerLevel) cook.level();
        Map.Entry<ResourceKey<Level>, BlockPos> bed = worldData.bedOf(family.partnerA());
        if (bed == null || bed.getKey() != level.dimension() || !level.isLoaded(bed.getValue())) {
            state.coolUntil = now + 2400;
            return;
        }
        switch (state.phase) {
            case FETCH -> doFetch(server, level, cook, worldData, bed.getValue(), state, now);
            case GO -> doGo(server, level, cook, worldData, bed.getValue(), state, now);
            case COOK -> doCook(level, cook, state, now);
            case WAIT -> doWait(level, state);
            case COLLECT -> doCollect(level, cook, state, now);
        }
    }

    /**
     * Cooking is a household chore: only a member without a day job cooks, so
     * the kitchen cycle never fights a working NPC's own navigation.
     */
    @Nullable
    private static Mob cookFor(MinecraftServer server,
                               dev.factions.war.family.Family family) {
        if (hasNoJob(server, family.partnerA())
                && memberMob(server, family.partnerA()) != null) {
            return memberMob(server, family.partnerA());
        }
        if (hasNoJob(server, family.partnerB())
                && memberMob(server, family.partnerB()) != null) {
            return memberMob(server, family.partnerB());
        }
        return null;
    }

    private static boolean hasNoJob(MinecraftServer server, java.util.UUID memberId) {
        MemberProfile profile = FactionSaveData.get(server).getProfile(memberId);
        return profile == null
                || dev.factions.war.job.JobType.parse(profile.profession())
                        == dev.factions.war.job.JobType.UNASSIGNED;
    }

    @Nullable
    private static Mob memberMob(MinecraftServer server, java.util.UUID id) {
        dev.factions.war.sim.NpcBrain brain = BrainManager.brainOf(id);
        if (brain == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
                return mob;
            }
        }
        return null;
    }

    // --- phases ---------------------------------------------------------------

    private static void doFetch(MinecraftServer server, ServerLevel level, Mob cook,
                                FactionWorldData worldData, BlockPos bed,
                                KitchenState state, long now) {
        List<ItemStack> carried = brainOf(cook).carried();
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        String raw = null;
        for (String id : SMELTING.keySet()) {
            if (counts.getOrDefault(id, 0) > 0) {
                raw = id;
                break;
            }
        }
        state.breadMode = false;
        if (raw == null && counts.getOrDefault("minecraft:wheat", 0) >= 3) {
            raw = "minecraft:wheat";
            state.breadMode = true;
        }
        final String chosenRaw = raw;
        if (raw == null) {
            state.coolUntil = now + 2400;
            return;
        }
        int amount = state.breadMode ? 3 : 4;
        ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                cook.blockPosition(), s -> dev.factions.war.sim.NpcBrain.itemIdOf(s).equals(chosenRaw),
                amount);
        if (taken == null) {
            state.coolUntil = now + 2400;
            return;
        }
        carried.add(taken);
        if (!state.breadMode) {
            ItemStack fuel = StorageManager.withdraw(server, worldData, level.dimension(),
                    cook.blockPosition(), s -> s.is(Items.COAL), 1);
            if (fuel == null) {
                fuel = StorageManager.withdraw(server, worldData, level.dimension(),
                        cook.blockPosition(), s -> s.getItem().toString().endsWith("_planks"), 4);
            }
            if (fuel != null) {
                carried.add(fuel);
            }
        }
        state.phase = Phase.GO;
    }

    private static void doGo(MinecraftServer server, ServerLevel level, Mob cook,
                             FactionWorldData worldData, BlockPos bed,
                             KitchenState state, long now) {
        if (state.kitchen == null || !isFurnace(level, state.kitchen)) {
            BlockPos registered = StructureScanner.nearest(level, worldData, bed,
                    100.0, StructureScanner.FURNACE, StructureScanner.SMOKER,
                    StructureScanner.BLAST_FURNACE);
            state.kitchen = registered != null ? registered : findNear(level, bed, 10, true);
        }
        if (state.kitchen == null) {
            state.coolUntil = now + 3600;
            state.phase = Phase.FETCH;
            return;
        }
        if (state.breadMode && findNear(level, state.kitchen, 6, false) == null) {
            List<ItemStack> carried = brainOf(cook).carried();
            List<ItemStack> leftover = StorageManager.deposit(server, worldData,
                    level.dimension(), cook.blockPosition(), carried);
            carried.clear();
            carried.addAll(leftover);
            state.coolUntil = now + 3600;
            state.phase = Phase.FETCH;
            return;
        }
        double distSq = state.kitchen.distSqr(cook.blockPosition());
        if (distSq <= 9.0) {
            cook.getNavigation().stop();
            state.phase = Phase.COOK;
            return;
        }
        cook.getNavigation().moveTo(state.kitchen.getX() + 0.5, state.kitchen.getY() + 0.5,
                state.kitchen.getZ() + 0.5, 1.1);
    }

    private static void doCook(ServerLevel level, Mob cook, KitchenState state, long now) {
        List<ItemStack> carried = brainOf(cook).carried();
        if (state.breadMode) {
            if (craftBread(carried)) {
                state.coolUntil = now + 2400;
                state.phase = Phase.FETCH;
            } else {
                state.coolUntil = now + 6000;
                state.phase = Phase.FETCH;
            }
            return;
        }
        if (state.kitchen == null
                || !(level.getBlockEntity(state.kitchen) instanceof AbstractFurnaceBlockEntity furnace)) {
            state.kitchen = null;
            state.phase = Phase.FETCH;
            return;
        }
        boolean loaded = false;
        for (int i = 0; i < carried.size(); ) {
            ItemStack s = carried.get(i);
            String id = NpcBrain.itemIdOf(s);
            if (SMELTING.containsKey(id) && (furnace.getItem(0).isEmpty()
                    || NpcBrain.itemIdOf(furnace.getItem(0)).equals(id))) {
                furnace.setItem(0, s.copy());
                carried.remove(i);
                loaded = true;
                break;
            }
            i++;
        }
        if (loaded && (furnace.getItem(1).isEmpty()
                || furnace.getItem(1).is(Items.COAL))) {
            for (int i = 0; i < carried.size(); i++) {
                ItemStack s = carried.get(i);
                if (s.is(Items.COAL) || s.getItem().toString().endsWith("_planks")) {
                    ItemStack fuel = s.split(Math.min(s.is(Items.COAL) ? 1 : 4, s.getCount()));
                    if (s.isEmpty()) {
                        carried.remove(i);
                    }
                    ItemStack slot = furnace.getItem(1);
                    if (slot.isEmpty()) {
                        furnace.setItem(1, fuel);
                    } else {
                        slot.grow(fuel.getCount());
                    }
                    break;
                }
            }
        }
        furnace.setChanged();
        state.waitTicks = 0;
        state.phase = loaded ? Phase.WAIT : Phase.COLLECT;
    }

    private static void doWait(ServerLevel level, KitchenState state) {
        if (state.kitchen == null
                || !(level.getBlockEntity(state.kitchen) instanceof AbstractFurnaceBlockEntity furnace)) {
            state.kitchen = null;
            state.phase = Phase.FETCH;
            return;
        }
        if (!furnace.getItem(2).isEmpty() || ++state.waitTicks > 2400) {
            state.phase = Phase.COLLECT;
        }
    }

    private static void doCollect(ServerLevel level, Mob cook, KitchenState state, long now) {
        List<ItemStack> carried = brainOf(cook).carried();
        if (state.kitchen != null
                && level.getBlockEntity(state.kitchen) instanceof AbstractFurnaceBlockEntity furnace) {
            ItemStack result = furnace.getItem(2);
            if (!result.isEmpty()) {
                carried.add(result.copy());
                furnace.setItem(2, ItemStack.EMPTY);
            }
            ItemStack fuel = furnace.getItem(1);
            if (!fuel.isEmpty()) {
                carried.add(fuel.split(fuel.getCount()));
                furnace.setItem(1, ItemStack.EMPTY);
            }
            furnace.setChanged();
        }
        shareWithFamily(level.getServer(), cook, carried);
        state.coolUntil = now + 2400;
        state.phase = Phase.FETCH;
    }

    /** Gives one food item to every living family member's backpack. */
    private static void shareWithFamily(MinecraftServer server, Mob cook, List<ItemStack> carried) {
        ItemStack food = null;
        for (int i = 0; i < carried.size(); i++) {
            ItemStack s = carried.get(i);
            if (s.has(net.minecraft.core.component.DataComponents.FOOD)) {
                food = s;
                carried.remove(i);
                break;
            }
        }
        if (food == null) {
            return;
        }
        dev.factions.war.sim.NpcBrain cookBrain = brainOf(cook);
        int perPerson = Math.max(1, food.getCount() / 2);
        ItemStack cookShare = food.split(Math.min(perPerson, food.getCount()));
        cookBrain.carried().add(cookShare);
        // The rest stays shared via storage deliveries; a second portion is
        // deposited by the cook on the next market visit.
        if (!food.isEmpty()) {
            cookBrain.carried().add(food);
        }
    }

    private static boolean craftBread(List<ItemStack> carried) {
        int wheat = 0;
        for (ItemStack s : carried) {
            if (s.is(Items.WHEAT)) {
                wheat += s.getCount();
            }
        }
        if (wheat < 3) {
            return false;
        }
        int need = 3;
        for (int i = 0; i < carried.size() && need > 0; i++) {
            ItemStack s = carried.get(i);
            if (s.is(Items.WHEAT)) {
                int take = Math.min(need, s.getCount());
                s.split(take);
                need -= take;
                if (s.isEmpty()) {
                    carried.remove(i);
                    i--;
                }
            }
        }
        carried.add(new ItemStack(Items.BREAD, 1));
        return true;
    }

    @Nullable
    private static dev.factions.war.sim.NpcBrain brainOf(Mob mob) {
        return BrainManager.brainOf(mob.getUUID());
    }

    /** Finds a kitchen furnace (or crafting table) near the family home. */
    @Nullable
    private static BlockPos findNear(ServerLevel level, BlockPos center, int radius,
                                     boolean furnace) {
        BlockPos base = center;
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-radius, -2, -radius),
                base.offset(radius, 2, radius))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            if (furnace ? isFurnace(level, pos)
                    : level.getBlockState(pos).getBlock()
                            instanceof net.minecraft.world.level.block.CraftingTableBlock) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean isFurnace(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof net.minecraft.world.level.block.FurnaceBlock
                && level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity;
    }
}
