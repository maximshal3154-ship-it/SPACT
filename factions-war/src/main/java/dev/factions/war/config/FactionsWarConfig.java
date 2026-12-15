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

    public static final ModConfigSpec.BooleanValue CARAVANS_ENABLED = BUILDER
            .comment("Enable faction caravans (physical trade between factions, spec 10).")
            .define("caravansEnabled", true);

    public static final ModConfigSpec.IntValue CARAVAN_INTERVAL = BUILDER
            .comment("Ticks between caravan dispatch passes.")
            .defineInRange("caravanIntervalTicks", 1200, 100, 1728000);

    public static final ModConfigSpec.IntValue CARAVAN_CAPACITY = BUILDER
            .comment("Max items one caravan can carry.")
            .defineInRange("caravanCapacity", 64, 1, 1728);

    public static final ModConfigSpec.IntValue CARAVAN_TARGET_STOCK = BUILDER
            .comment("Stock level treated as comfortable: surplus above it is exported, stock below it is imported.")
            .defineInRange("caravanTargetStock", 96, 8, 4096);

    public static final ModConfigSpec.IntValue CARAVAN_MAX_DISTANCE = BUILDER
            .comment("Max distance (blocks) between storages a caravan serves.")
            .defineInRange("caravanMaxDistance", 256, 32, 4096);

    public static final ModConfigSpec.IntValue DIPLO_INTERVAL = BUILDER
            .comment("Ticks between autonomous diplomacy council passes (spec 15.1, 21).")
            .defineInRange("diplomacyIntervalTicks", 1200, 100, 1728000);

    public static final ModConfigSpec.IntValue DIPLO_GIFT_MINOR = BUILDER
            .comment("Minor iron units in one diplomatic gift; taken from real storages.")
            .defineInRange("diplomacyGiftMinor", 27, 0, 1728);

    public static final ModConfigSpec.IntValue DIPLO_GIFT_RELATION = BUILDER
            .comment("Relation gained per delivered diplomatic gift.")
            .defineInRange("diplomacyGiftRelation", 6, 0, 100);

    public static final ModConfigSpec.IntValue PEACE_OFFER_RELATION = BUILDER
            .comment("Relation gained per autonomous peace offer in a prolonged war.")
            .defineInRange("peaceOfferRelation", 25, 0, 100);

    public static final ModConfigSpec.IntValue CARAVAN_TRADE_RELATION = BUILDER
            .comment("Relation gained per completed caravan (trade partners grow closer).")
            .defineInRange("caravanTradeRelation", 3, 0, 100);

    public static final ModConfigSpec.IntValue CARAVAN_LOST_RELATION = BUILDER
            .comment("Relation lost per caravan lost on the route.")
            .defineInRange("caravanLostRelation", 8, 0, 100);

    public static final ModConfigSpec.BooleanValue MOBILIZATION_ENABLED = BUILDER
            .comment("Autonomous militia mobilization while at war (spec 17.1).")
            .define("mobilizationEnabled", true);

    public static final ModConfigSpec.IntValue MOBILIZE_PERCENT = BUILDER
            .comment("Percent of members mobilized as militia while at war.")
            .defineInRange("mobilizePercent", 50, 0, 100);

    public static final ModConfigSpec.IntValue MILITIA_INTERVAL = BUILDER
            .comment("Ticks between mobilization/demobilization passes.")
            .defineInRange("militiaIntervalTicks", 600, 100, 1728000);

    public static final ModConfigSpec.BooleanValue BATTLES_ENABLED = BUILDER
            .comment("Battle tracking with morale and retreats (spec 19).")
            .define("battlesEnabled", true);

    public static final ModConfigSpec.IntValue BATTLE_INTERVAL = BUILDER
            .comment("Ticks between battle/siege passes.")
            .defineInRange("battleIntervalTicks", 400, 100, 1728000);

    public static final ModConfigSpec.IntValue RETREAT_MORALE = BUILDER
            .comment("Below this morale a side disengages and retreats home (spec 19.3).")
            .defineInRange("retreatMorale", 30, 0, 100);

    public static final ModConfigSpec.BooleanValue SIEGE_ENABLED = BUILDER
            .comment("Attackers holding an undefended enemy storage loot it (spec 20).")
            .define("siegeEnabled", true);

    public static final ModConfigSpec.IntValue SIEGE_LOOT_PASSES = BUILDER
            .comment("Siege passes an undefended storage must be held before it is looted.")
            .defineInRange("siegeLootPasses", 10, 1, 1000);

    public static final ModConfigSpec.IntValue MAX_BUILD_PROJECTS = BUILDER
            .defineInRange("maxActiveBuildProjects", 8, 0, 128);

    public static final ModConfigSpec.BooleanValue CONSTRUCTION_ENABLED = BUILDER
            .comment("Builders physically raise blueprints (town hall, castle) from real stored blocks.")
            .define("constructionEnabled", true);

    public static final ModConfigSpec.BooleanValue AUTO_BUILD_ENABLED = BUILDER
            .comment("Faction councils autonomously decide what to build and where (spec 12, 15.2); MANUAL governance mode is exempt.")
            .define("autoBuildEnabled", true);

    public static final ModConfigSpec.IntValue AUTO_BUILD_INTERVAL = BUILDER
            .comment("Ticks between autonomous construction-planning passes.")
            .defineInRange("autoBuildIntervalTicks", 1200, 100, 1728000);

    public static final ModConfigSpec.IntValue AUTO_BUILD_WALL_MIN_MEMBERS = BUILDER
            .comment("Population a faction needs before its council walls in the settlement outside of war.")
            .defineInRange("autoBuildWallMinMembers", 6, 1, 200);

    public static final ModConfigSpec.BooleanValue BRAIN_ENABLED = BUILDER
            .comment("Each faction is run by a small neural-network brain that scores actions, executes them and learns from outcomes (spec 31.1); when off, the fixed BuildNeedPolicy heuristic plans construction instead.")
            .define("brainEnabled", true);

    public static final ModConfigSpec.BooleanValue COLONIES_ENABLED = BUILDER
            .comment("Factions found production, mining, agricultural or universal colonies when they grow (spec 14.1).")
            .define("coloniesEnabled", true);

    public static final ModConfigSpec.BooleanValue UNION_ENABLED = BUILDER
            .comment("Allied AI civilizations may merge into one (user-requested endgame); grudges and player factions block it.")
            .define("unionEnabled", true);

    public static final ModConfigSpec.IntValue UNION_RELATION = BUILDER
            .comment("Relation an AI pair needs before they unite into one civilization.")
            .defineInRange("unionRelation", 85, 0, 100);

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

    public static final ModConfigSpec.IntValue FOOD_PRICE_TARGET_STOCK = BUILDER
            .comment("Per-good stock level considered comfortable; below it prices rise.")
            .defineInRange("foodPriceTargetStock", 8, 0, 1024);

    public static final ModConfigSpec.IntValue FOOD_PRICE_SCARCITY_STEP = BUILDER
            .comment("Currency items added to the price per missing unit below the target stock.")
            .defineInRange("foodPriceScarcityStep", 1, 0, 64);

    public static final ModConfigSpec.BooleanValue FAMILIES_ENABLED = BUILDER
            .comment("Unpaired adult members who meet form families; births go into families with room.")
            .define("familiesEnabled", true);

    public static final ModConfigSpec.IntValue FAMILY_PAIR_RADIUS = BUILDER
            .comment("Two unpaired members form a family when both entities are within this radius.")
            .defineInRange("familyPairRadius", 16, 4, 128);

    public static final ModConfigSpec.IntValue FAMILY_MAX_CHILDREN = BUILDER
            .comment("Upper bound of planned children per family (actual target is random 1..N).")
            .defineInRange("familyMaxChildren", 4, 1, 8);

    public static final ModConfigSpec.IntValue BUSINESS_PAYDAY_LIMIT = BUILDER
            .comment("Max currency items a business owner withdraws from their shop per payday.")
            .defineInRange("businessPaydayLimit", 16, 1, 256);

    public static final ModConfigSpec.IntValue WAGE_EVENING_TICKS = BUILDER
            .comment("Day time (0..24000) when wages are paid; -1 switches back to interval mode.")
            .defineInRange("wageEveningTicks", 11000, -1, 24000);

    public static final ModConfigSpec.IntValue TAX_RATE_PERCENT = BUILDER
            .comment("Percent of wages and business revenue paid into the treasury as real items.")
            .defineInRange("taxRatePercent", 10, 0, 50);

    public static final ModConfigSpec.ConfigValue<String> MEAL_TIMES = BUILDER
            .comment("Comma-separated day times when NPCs eat and buy food (2-3 meals a day).")
            .define("mealTimes", "6000,13000,19000");

    public static final ModConfigSpec.BooleanValue KITCHENS_ENABLED = BUILDER
            .comment("Families cook raw food in a real furnace near their home and eat the result.")
            .define("kitchensEnabled", true);

    public static final ModConfigSpec.BooleanValue SETTLEMENT_CHUNKS_ENABLED = BUILDER
            .comment("Keep settlement chunks ticking while a member is there and a player is nearby.")
            .define("settlementChunkLoadingEnabled", true);

    public static final ModConfigSpec.IntValue SETTLEMENT_PLAYER_RADIUS = BUILDER
            .comment("Settlement chunks load only while a player is within this radius of the settlement.")
            .defineInRange("settlementPlayerRadius", 128, 32, 512);

    public static final ModConfigSpec.IntValue SETTLEMENT_NPC_RADIUS = BUILDER
            .comment("A faction member within this radius of the settlement anchor keeps it loaded.")
            .defineInRange("settlementNpcRadius", 64, 16, 256);

    public static final ModConfigSpec.IntValue EXCHANGE_BASE_RATE = BUILDER
            .comment("Base exchange rate: iron nuggets paid per one gold nugget at equal reserves.")
            .defineInRange("exchangeBaseRate", 3, 1, 9);

    public static final ModConfigSpec.IntValue CHRONICLE_LIMIT = BUILDER
            .comment("Max stored chronicle events per world.")
            .defineInRange("chronicleLimit", 1000, 10, 100000);

    public static final ModConfigSpec.BooleanValue ROADS_ENABLED = BUILDER
            .comment("Builders physically lay planned roads from stored blocks (stage 9).")
            .define("roadsEnabled", true);

    public static final ModConfigSpec.ConfigValue<String> ROAD_TIER_BLOCKS = BUILDER
            .comment("Vanilla block ids per road tier: trail, road, paved.")
            .define("roadTierBlocks", "minecraft:coarse_dirt,minecraft:gravel,minecraft:cobblestone");

    public static final ModConfigSpec.ConfigValue<String> ROAD_BRIDGE_BLOCK = BUILDER
            .comment("Vanilla block used to bridge water cells.")
            .define("roadBridgeBlock", "minecraft:oak_planks");

    public static final ModConfigSpec.IntValue ROAD_UPGRADE_LOAD = BUILDER
            .comment("Uses (NPC passes) that earn a road its next tier (spec 13.2).")
            .defineInRange("roadUpgradeLoad", 64, 1, 1000000);

    public static final ModConfigSpec.IntValue ROAD_REPAIR_SCAN = BUILDER
            .comment("Road cells one upkeep pass verifies per edge.")
            .defineInRange("roadRepairScan", 64, 8, 4096);

    public static final ModConfigSpec.IntValue STRUCTURE_SCAN_INTERVAL = BUILDER
            .comment("Ticks between structure-registry scan passes (stage 10).")
            .defineInRange("structureScanInterval", 600, 20, 1728000);

    public static final ModConfigSpec.IntValue STRUCTURE_SCAN_RADIUS = BUILDER
            .comment("Radius (blocks) scanned around each anchor for functional blocks.")
            .defineInRange("structureScanRadius", 24, 4, 64);

    public static final ModConfigSpec.BooleanValue SOCIAL_ENABLED = BUILDER
            .comment("Social simulation: loyalty, unrest, revolts and succession (stage 16).")
            .define("socialEnabled", true);

    public static final ModConfigSpec.IntValue SOCIAL_INTERVAL = BUILDER
            .comment("Ticks between social passes (loyalty and unrest updates).")
            .defineInRange("socialIntervalTicks", 1200, 100, 1728000);

    public static final ModConfigSpec.IntValue REVOLT_LOYALTY_THRESHOLD = BUILDER
            .comment("Average faction loyalty below which unrest grows toward a revolt.")
            .defineInRange("revoltLoyaltyThreshold", 25, 0, 100);

    public static final ModConfigSpec.IntValue REVOLT_MIN_MEMBERS = BUILDER
            .comment("Minimum members kept in the mother faction; a revolt also needs this + 2 total.")
            .defineInRange("revoltMinMembers", 3, 1, 200);

    public static final ModConfigSpec.BooleanValue SUCCESSION_ENABLED = BUILDER
            .comment("NPC leader death passes rule to an heir (spec 21.2).")
            .define("successionEnabled", true);

    public static final ModConfigSpec.BooleanValue REMOTE_SIM_ENABLED = BUILDER
            .comment("Abstract simulation while the settlement is unloaded, reconciled on load (spec 32).")
            .define("remoteSimEnabled", true);

    public static final ModConfigSpec.IntValue REMOTE_SIM_INTERVAL = BUILDER
            .comment("Ticks between remote-simulation passes.")
            .defineInRange("remoteSimIntervalTicks", 1200, 100, 1728000);

    public static final ModConfigSpec.IntValue REMOTE_FOOD_PER_MEMBER_PER_DAY = BUILDER
            .comment("Food items one member consumes per game day while the settlement is unloaded.")
            .defineInRange("remoteFoodPerMemberPerDay", 3, 0, 64);

    public static final ModConfigSpec.IntValue REMOTE_MINE_PER_PASS = BUILDER
            .comment("Max ore blocks one remote pass may claim for deferred delivery (spec 7.3).")
            .defineInRange("remoteMinePerPass", 8, 0, 256);

    public static final ModConfigSpec.IntValue REMOTE_TOOL_USES = BUILDER
            .comment("Ore blocks one pickaxe covers in remote mining; the tool is removed from a real storage.")
            .defineInRange("remoteToolUses", 60, 1, 4096);

    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING = BUILDER
            .comment("Verbose diagnostic logging.")
            .define("debugLogging", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FactionsWarConfig() {
    }
}
