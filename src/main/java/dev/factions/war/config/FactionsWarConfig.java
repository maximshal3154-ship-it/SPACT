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
