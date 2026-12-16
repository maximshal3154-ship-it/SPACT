package dev.factions.war.job;

import java.util.Map;
import java.util.Set;

/**
 * Demand model (spec 15.2): vacancies are computed from real storage counts and
 * population. Pure logic, unit-tested. JobBoard applies these to unassigned
 * members; members keep skills when switching jobs.
 */
public final class VacancyModel {

    /** Vanilla items the simulation counts as food. */
    public static final Set<String> FOOD_ITEMS = Set.of(
            "minecraft:bread", "minecraft:wheat", "minecraft:carrot", "minecraft:potato",
            "minecraft:baked_potato", "minecraft:beetroot", "minecraft:apple",
            "minecraft:porkchop", "minecraft:cooked_porkchop", "minecraft:beef",
            "minecraft:cooked_beef", "minecraft:chicken", "minecraft:cooked_chicken",
            "minecraft:mutton", "minecraft:cooked_mutton", "minecraft:rabbit",
            "minecraft:cooked_rabbit", "minecraft:cod", "minecraft:cooked_cod",
            "minecraft:salmon", "minecraft:cooked_salmon", "minecraft:pumpkin_pie",
            "minecraft:sweet_berries", "minecraft:golden_carrot");

    public static final Set<String> WOOD_ITEMS = Set.of(
            "minecraft:oak_log", "minecraft:spruce_log", "minecraft:birch_log",
            "minecraft:jungle_log", "minecraft:acacia_log", "minecraft:dark_oak_log",
            "minecraft:mangrove_log", "minecraft:cherry_log", "minecraft:pale_oak_log",
            "minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:birch_planks",
            "minecraft:jungle_planks", "minecraft:acacia_planks", "minecraft:dark_oak_planks",
            "minecraft:mangrove_planks", "minecraft:cherry_planks", "minecraft:pale_oak_planks");

    public static final Set<String> METAL_ITEMS = Set.of(
            "minecraft:raw_iron", "minecraft:iron_ingot", "minecraft:iron_nugget",
            "minecraft:raw_copper", "minecraft:copper_ingot", "minecraft:raw_gold",
            "minecraft:gold_ingot", "minecraft:gold_nugget", "minecraft:coal");

    public static final Set<String> RAW_METAL_ITEMS = Set.of(
            "minecraft:raw_iron", "minecraft:raw_gold", "minecraft:raw_copper");

    private VacancyModel() {
    }

    private static int sum(Map<String, Integer> counts, Set<String> items) {
        int total = 0;
        for (String id : items) {
            total += counts.getOrDefault(id, 0);
        }
        return total;
    }

    /**
     * @param counts    aggregated storage counts (itemId -> count)
     * @param population faction member count (excluding players)
     * @param current    current assignment counts per job
     * @return additional members to assign per job
     */
    public static Map<JobType, Integer> computeVacancies(Map<String, Integer> counts,
                                                         int population,
                                                         Map<JobType, Integer> current) {
        return computeVacancies(counts, population, current, 0);
    }

    /**
     * Same model with an explicit number of active construction sites: each
     * site makes up to 2 builder vacancies (spec 11.2, building brigades).
     */
    public static Map<JobType, Integer> computeVacancies(Map<String, Integer> counts,
                                                         int population,
                                                         Map<JobType, Integer> current,
                                                         int builderSlots) {
        int pop = Math.max(0, population);
        Map<JobType, Integer> want = new java.util.EnumMap<>(JobType.class);

        int food = sum(counts, FOOD_ITEMS);
        int foodTarget = pop * 4 + 8;
        if (food < foodTarget) {
            want.put(JobType.FARMER, Math.min(pop, Math.max(1, (foodTarget - food + 15) / 16)));
        }

        int wood = sum(counts, WOOD_ITEMS);
        if (wood < 32) {
            want.put(JobType.LUMBERJACK, 1);
        }

        int metal = sum(counts, METAL_ITEMS);
        if (metal < 32) {
            want.put(JobType.MINER, 1);
        }

        int rawMetal = sum(counts, RAW_METAL_ITEMS);
        if (rawMetal >= 4) {
            want.put(JobType.SMITH, 1);
        }

        if (builderSlots > 0) {
            want.put(JobType.BUILDER, Math.min(2, builderSlots));
        }

        // Stage 20.3/20.6 professions (spec 16: scouting, real food variety).
        if (pop >= 4) {
            want.put(JobType.SCOUT, 1); // every civilization keeps exploring
        }
        if (food < foodTarget && pop >= 3) {
            want.put(JobType.HUNTER, 1); // hunger: hunt real animals
        }
        if (pop >= 6) {
            want.put(JobType.FISHER, 1);
        }

        Map<JobType, Integer> toAssign = new java.util.EnumMap<>(JobType.class);
        int totalAssigned = 0;
        for (JobType job : JobType.values()) {
            if (job == JobType.UNASSIGNED) {
                continue;
            }
            int need = want.getOrDefault(job, 0) - current.getOrDefault(job, 0);
            if (need > 0) {
                toAssign.put(job, need);
                totalAssigned += need;
            }
        }
        while (totalAssigned > pop) {
            JobType biggest = null;
            int max = 0;
            for (Map.Entry<JobType, Integer> e : toAssign.entrySet()) {
                if (e.getValue() > max) {
                    max = e.getValue();
                    biggest = e.getKey();
                }
            }
            if (biggest == null) {
                break;
            }
            toAssign.put(biggest, max - 1);
            totalAssigned--;
            if (max - 1 == 0) {
                toAssign.remove(biggest);
            }
        }
        return toAssign;
    }
}
