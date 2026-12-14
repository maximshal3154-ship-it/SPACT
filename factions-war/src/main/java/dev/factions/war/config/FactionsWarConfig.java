package dev.factions.war.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Common config (spec 34, 36). Values here gate future systems; the core build
 * uses chronicleLimit and debug logging.
 */
public final class FactionsWarConfig {

    public enum SimMode { LIGHT, NORMAL, MAX }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<SimMode> SIMULATION_MODE = BUILDER
            .comment("light | normal | max — update frequency, active task counts and simulation depth")
            .defineEnum("simulationMode", SimMode.NORMAL);

    public static final ModConfigSpec.IntValue AI_TICK_INTERVAL = BUILDER
            .comment("Ticks between decision passes for one NPC brain.")
            .defineInRange("aiTickInterval", 40, 1, 12000);

    public static final ModConfigSpec.IntValue SCAN_BLOCK_BUDGET = BUILDER
            .comment("Blocks one NPC may inspect per decision pass when scanning for work targets.")
            .defineInRange("scanBlockBudget", 512, 16, 8192);

    public static final ModConfigSpec.IntValue GATHER_RADIUS = BUILDER
            .comment("Horizontal radius (blocks) NPCs scan for gather targets.")
            .defineInRange("gatherRadius", 24, 8, 64);

    public static final ModConfigSpec.IntValue CARRY_STACK_LIMIT = BUILDER
            .comment("How many item stacks an NPC can carry to storage before delivering.")
            .defineInRange("carryStackLimit", 4, 1, 16);

    public static final ModConfigSpec.IntValue MAX_ACTIVE_NPCS = BUILDER
            .comment("Hard cap of fully simulated NPCs near players.")
            .defineInRange("maxActiveNpcs", 64, 1, 1024);

    public static final ModConfigSpec.IntValue MAX_ACTIVE_CARAVANS = BUILDER
            .defineInRange("maxActiveCaravans", 8, 0, 128);

    public static final ModConfigSpec.IntValue MAX_BUILD_PROJECTS = BUILDER
            .defineInRange("maxActiveBuildProjects", 8, 0, 128);

    public static final ModConfigSpec.IntValue PATHFIND_NODE_BUDGET = BUILDER
            .comment("Max pathfinding nodes per search (spec 34).")
            .defineInRange("pathfindNodeBudget", 4096, 64, 262144);

    public static final ModConfigSpec.BooleanValue POPULATION_GROWTH_ENABLED = BUILDER
            .comment("Enable natural population growth (spawns existing vanilla mobs from the faction preset).")
            .define("populationGrowthEnabled", true);

    public static final ModConfigSpec.IntValue POPULATION_GROWTH_INTERVAL = BUILDER
            .comment("Ticks between population growth passes for every faction.")
            .defineInRange("populationGrowthIntervalTicks", 6000, 20, 1728000);

    public static final ModConfigSpec.IntValue POPULATION_GROWTH_FOOD_COST = BUILDER
            .comment("Food items physically withdrawn from faction storages per newborn.")
            .defineInRange("populationGrowthFoodCost", 3, 1, 64);

    public static final ModConfigSpec.IntValue POPULATION_GROWTH_MAX_BIRTHS = BUILDER
            .comment("Max newborns per faction per growth pass.")
            .defineInRange("populationGrowthMaxBirths", 1, 1, 16);

    public static final ModConfigSpec.IntValue POPULATION_CAP = BUILDER
            .comment("Max NPC members per faction; natural growth stops at this size.")
            .defineInRange("populationCap", 24, 2, 512);

    public static final ModConfigSpec.BooleanValue POPULATION_GROWTH_REQUIRES_HOUSING = BUILDER
            .comment("Growth requires a free vanilla bed near faction storage; the newborn claims it as housing.")
            .define("populationGrowthRequiresHousing", true);

    public static final ModConfigSpec.IntValue HOUSING_SCAN_RADIUS = BUILDER
            .comment("Horizontal radius (blocks) scanned around a storage for free beds.")
            .defineInRange("housingScanRadius", 16, 4, 64);

    public static final ModConfigSpec.BooleanValue WAGES_ENABLED = BUILDER
            .comment("Pay wages from real faction storages to working NPCs (stage 6).")
            .define("wagesEnabled", true);

    public static final ModConfigSpec.IntValue WAGE_INTERVAL = BUILDER
            .comment("Ticks between wage payouts for every faction.")
            .defineInRange("wageIntervalTicks", 6000, 20, 1728000);

    public static final ModConfigSpec.ConfigValue<String> WAGE_ITEM = BUILDER
            .comment("Vanilla item id used as currency for wages.")
            .define("wageItem", "minecraft:iron_nugget");

    public static final ModConfigSpec.IntValue WAGE_COUNT = BUILDER
            .comment("Wage items paid per working NPC per payout.")
            .defineInRange("wageCount", 1, 1, 64);

    public static final ModConfigSpec.ConfigValue<String> FOOD_PRICE_ITEM = BUILDER
            .comment("Vanilla item id NPCs pay for food at the market (a faction storage).")
            .define("foodPriceItem", "minecraft:iron_nugget");

    public static final ModConfigSpec.IntValue FOOD_PRICE_COUNT = BUILDER
            .comment("Price items an NPC pays into the market per food item eaten.")
            .defineInRange("foodPriceCount", 1, 0, 64);

    public static final ModConfigSpec.IntValue CHRONICLE_LIMIT = BUILDER
            .comment("Max stored chronicle events per world.")
            .defineInRange("chronicleLimit", 1000, 10, 100000);

    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING = BUILDER
            .comment("Verbose diagnostic logging.")
            .define("debugLogging", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FactionsWarConfig() {
    }
}
