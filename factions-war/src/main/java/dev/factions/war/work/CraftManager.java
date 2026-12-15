package dev.factions.war.work;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.StructureScanner;
import dev.factions.war.sim.NpcBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CraftingTableBlock;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vanilla crafting at real crafting tables (spec 6, 7.4). Recipes are handled
 * programmatically from real carried items: inputs are removed from the NPC's
 * cargo, the vanilla result is added. Nothing is created that vanilla crafting
 * would not produce. Crafting happens opportunistically when the NPC stands
 * near a table (or the recipe is small enough for the 2x2 inventory grid), so
 * it never fights the gather navigation.
 */
public final class CraftManager {

    /** One vanilla recipe the simulation can execute. */
    public record Recipe(String resultId, int resultCount,
                         List<Ingredient> inputs, boolean needsTable) {
    }

    public record Ingredient(java.util.function.Predicate<String> matcher, int count) {
    }

    private static final List<Recipe> RECIPES = List.of(
            logToPlanks("minecraft:oak_log", "minecraft:oak_planks"),
            logToPlanks("minecraft:spruce_log", "minecraft:spruce_planks"),
            logToPlanks("minecraft:birch_log", "minecraft:birch_planks"),
            logToPlanks("minecraft:dark_oak_log", "minecraft:dark_oak_planks"),
            logToPlanks("minecraft:acacia_log", "minecraft:acacia_planks"),
            logToPlanks("minecraft:jungle_log", "minecraft:jungle_planks"),
            logToPlanks("minecraft:cherry_log", "minecraft:cherry_planks"),
            logToPlanks("minecraft:mangrove_log", "minecraft:mangrove_planks"),
            logToPlanks("minecraft:pale_oak_log", "minecraft:pale_oak_planks"),
            new Recipe("minecraft:stick", 4,
                    List.of(new Ingredient(CraftManager::isPlanks, 2)), false),
            new Recipe("minecraft:torch", 4,
                    List.of(new Ingredient(id -> id.equals("minecraft:coal"), 1),
                            new Ingredient(CraftManager::isStick, 1)), false),
            new Recipe("minecraft:bread", 1,
                    List.of(new Ingredient(id -> id.equals("minecraft:wheat"), 3)), true),
            new Recipe("minecraft:iron_nugget", 9,
                    List.of(new Ingredient(id -> id.equals("minecraft:iron_ingot"), 1)), false),
            new Recipe("minecraft:gold_nugget", 9,
                    List.of(new Ingredient(id -> id.equals("minecraft:gold_ingot"), 1)), false));

    private CraftManager() {
    }

    private static Recipe logToPlanks(String log, String planks) {
        return new Recipe(planks, 4,
                List.of(new Ingredient(id -> id.equals(log), 1)), false);
    }

    private static boolean isPlanks(String id) {
        return id.endsWith("_planks");
    }

    private static boolean isStick(String id) {
        return id.equals("minecraft:stick");
    }

    /**
     * Pure matching logic (unit-tested): the first recipe fully covered by the
     * carried items, or null.
     */
    @Nullable
    public static Recipe planFor(Map<String, Integer> carriedCounts) {
        for (Recipe recipe : RECIPES) {
            boolean all = true;
            for (Ingredient in : recipe.inputs()) {
                int have = carriedCounts.entrySet().stream()
                        .filter(e -> in.matcher().test(e.getKey()))
                        .mapToInt(Map.Entry::getValue).sum();
                if (have < in.count()) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return recipe;
            }
        }
        return null;
    }

    /**
     * Opportunistic crafting: only when the NPC is idle enough that it does not
     * disturb an ongoing gather/smelt trip, and (for table recipes) when a real
     * crafting table is within reach.
     */
    public static boolean tick(MinecraftServer server, ServerLevel level, Mob mob,
                               NpcBrain brain, FactionWorldData worldData, boolean idleEnough) {
        if (!idleEnough) {
            return false;
        }
        List<ItemStack> carried = brain.carried();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemStack s : carried) {
            if (!s.isEmpty()) {
                counts.merge(NpcBrain.itemIdOf(s), s.getCount(), Integer::sum);
            }
        }
        Recipe recipe = planFor(counts);
        if (recipe == null) {
            return false;
        }
        if (recipe.needsTable() && findTable(level, mob, 6, worldData) == null) {
            return false;
        }
        boolean tookAnything = false;
        for (Ingredient in : recipe.inputs()) {
            int need = in.count();
            for (int i = 0; i < carried.size() && need > 0; i++) {
                ItemStack s = carried.get(i);
                if (!s.isEmpty() && in.matcher().test(NpcBrain.itemIdOf(s))) {
                    int take = Math.min(need, s.getCount());
                    s.split(take);
                    need -= take;
                    tookAnything = true;
                    if (s.isEmpty()) {
                        carried.remove(i);
                        i--;
                    }
                }
            }
        }
        if (tookAnything) {
            ItemStack result = new ItemStack(
                    net.minecraft.core.registries.BuiltInRegistries.ITEM
                            .get(net.minecraft.resources.ResourceLocation.parse(recipe.resultId())),
                    recipe.resultCount());
            carried.add(result);
            return true;
        }
        return false;
    }

    @Nullable
    private static BlockPos findTable(ServerLevel level, Mob mob, int radius,
                                      FactionWorldData worldData) {
        BlockPos registered = StructureScanner.nearest(level, worldData, mob.blockPosition(),
                (double) radius * radius, StructureScanner.CRAFTING_TABLE);
        if (registered != null) {
            return registered;
        }
        BlockPos base = mob.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-radius, -1, -radius),
                base.offset(radius, 1, radius))) {
            if (level.getBlockState(pos).getBlock() instanceof CraftingTableBlock) {
                return pos.immutable();
            }
        }
        return null;
    }
}
