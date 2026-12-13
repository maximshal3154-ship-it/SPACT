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
            .comment("Ticks between strategic AI steps for one faction.")
            .defineInRange("aiTickInterval", 100, 1, 12000);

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
