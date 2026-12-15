package dev.factions.war.remote;

import javax.annotation.Nullable;

/**
 * Vanilla drop mapping for ore blocks (spec 7.3): what one remote-mined ore
 * block yields without fortune or silk touch. Pure data, no registries — the
 * block id is verified against the real world before anything is delivered.
 */
public final class OreDrops {

    public record Drop(String itemId, int count) {
    }

    private OreDrops() {
    }

    /**
     * @param blockId vanilla block id, e.g. {@code minecraft:deepslate_diamond_ore}
     * @return the unsmelted vanilla drop, or null for non-ore blocks
     */
    @Nullable
    public static Drop dropFor(String blockId) {
        String deepslate = blockId.startsWith("minecraft:deepslate_")
                ? "minecraft:" + blockId.substring("minecraft:deepslate_".length())
                : blockId;
        return switch (deepslate) {
            case "minecraft:coal_ore" -> new Drop("minecraft:coal", 1);
            case "minecraft:iron_ore" -> new Drop("minecraft:raw_iron", 1);
            case "minecraft:copper_ore" -> new Drop("minecraft:raw_copper", 2);
            case "minecraft:gold_ore" -> new Drop("minecraft:raw_gold", 1);
            case "minecraft:redstone_ore" -> new Drop("minecraft:redstone", 4);
            case "minecraft:lapis_ore" -> new Drop("minecraft:lapis_lazuli", 6);
            case "minecraft:diamond_ore" -> new Drop("minecraft:diamond", 1);
            case "minecraft:emerald_ore" -> new Drop("minecraft:emerald", 1);
            default -> null;
        };
    }

    /** True when the block id is any remotely minable vanilla ore. */
    public static boolean isOre(String blockId) {
        return dropFor(blockId) != null;
    }
}
