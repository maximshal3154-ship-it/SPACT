package dev.factions.war.build;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of faction architectures (stage 19, spec 11.3): four styles per
 * preset faction, all built strictly from vanilla blocks (spec 2). Unknown
 * (player-founded) factions fall back to the independent clan palette.
 */
public final class ArchStyles {

    private static final Map<String, List<ArchStyle>> BY_FACTION = new LinkedHashMap<>();

    public static final String INDEPENDENT_CLAN = "independent_clan";

    private static final ArchStyle HOMESTEAD = new ArchStyle("homestead",
            "cobblestone", "oak_log", "oak_planks", "cobblestone", "oak_door", "torch");
    private static final ArchStyle SOD_HOUSE = new ArchStyle("sod_house",
            "dirt", "coarse_dirt", "grass_block", "dirt", "oak_door", "torch");
    private static final ArchStyle ANDESITE_WORKS = new ArchStyle("andesite_works",
            "andesite", "polished_andesite", "cobblestone", "andesite", "spruce_door", "lantern");
    private static final ArchStyle SALVAGE_YARD = new ArchStyle("salvage_yard",
            "oak_planks", "iron_block", "gravel", "oak_planks", "birch_door", "lantern");

    static {
        BY_FACTION.put("bone_kingdom", List.of(
                new ArchStyle("bone_ossuary", "bone_block", "coal_block",
                        "bone_block", "bone_block", "spruce_door", "soul_torch"),
                new ArchStyle("deep_crypt", "deepslate_bricks", "deepslate_tiles",
                        "cobbled_deepslate", "deepslate_bricks", "iron_door", "soul_lantern"),
                new ArchStyle("mossy_barrow", "mossy_stone_bricks", "mossy_cobblestone",
                        "coarse_dirt", "mossy_stone_bricks", "oak_door", "torch"),
                new ArchStyle("black_keep", "blackstone", "polished_blackstone_bricks",
                        "polished_blackstone", "blackstone", "dark_oak_door", "soul_lantern")));
        BY_FACTION.put("villager_union", List.of(
                new ArchStyle("plains_house", "oak_planks", "stripped_oak_log",
                        "cobblestone", "oak_planks", "oak_door", "torch"),
                new ArchStyle("taiga_house", "spruce_planks", "stripped_spruce_log",
                        "cobblestone", "spruce_planks", "spruce_door", "lantern"),
                new ArchStyle("savanna_house", "acacia_planks", "stripped_acacia_log",
                        "coarse_dirt", "acacia_planks", "acacia_door", "lantern"),
                new ArchStyle("desert_house", "sandstone", "cut_sandstone",
                        "smooth_sandstone", "sandstone", "spruce_door", "lantern")));
        BY_FACTION.put("raider_guild", List.of(
                new ArchStyle("dark_outpost", "dark_oak_planks", "stripped_dark_oak_log",
                        "cobblestone", "dark_oak_planks", "dark_oak_door", "torch"),
                new ArchStyle("war_camp", "cobblestone", "coarse_dirt",
                        "dirt", "spruce_planks", "oak_door", "torch"),
                new ArchStyle("stone_priory", "stone_bricks", "andesite",
                        "polished_andesite", "stone_bricks", "spruce_door", "lantern"),
                new ArchStyle("siege_works", "andesite", "cobblestone",
                        "gravel", "andesite", "oak_door", "torch")));
        BY_FACTION.put("golden_alliance", List.of(
                new ArchStyle("gilded_bastion", "stone_bricks", "gold_block",
                        "smooth_stone", "stone_bricks", "iron_door", "sea_lantern"),
                new ArchStyle("crimson_hall", "crimson_planks", "red_nether_bricks",
                        "polished_blackstone", "crimson_planks", "crimson_door", "glowstone"),
                new ArchStyle("basalt_keep", "basalt", "polished_basalt",
                        "blackstone", "basalt", "dark_oak_door", "soul_lantern"),
                new ArchStyle("gold_hoard", "end_stone_bricks", "gold_block",
                        "polished_diorite", "end_stone_bricks", "iron_door", "glowstone")));
        BY_FACTION.put("fire_cult", List.of(
                new ArchStyle("magma_shrine", "magma_block", "blackstone",
                        "netherrack", "magma_block", "crimson_door", "soul_torch"),
                new ArchStyle("soul_pit", "blackstone", "soul_sand",
                        "soul_soil", "blackstone", "crimson_door", "soul_torch"),
                new ArchStyle("obsidian_altar", "obsidian", "crying_obsidian",
                        "polished_blackstone_bricks", "obsidian", "iron_door", "glowstone"),
                new ArchStyle("blaze_forge", "nether_bricks", "red_nether_bricks",
                        "nether_bricks", "nether_bricks", "crimson_door", "glowstone")));
        BY_FACTION.put("ender_cult", List.of(
                new ArchStyle("purpur_pavilion", "purpur_block", "purpur_pillar",
                        "end_stone_bricks", "purpur_block", "iron_door", "end_rod"),
                new ArchStyle("void_bastion", "end_stone_bricks", "purpur_block",
                        "end_stone", "end_stone_bricks", "iron_door", "end_rod"),
                new ArchStyle("chorus_garden", "end_stone", "purpur_block",
                        "end_stone", "end_stone", "oak_door", "end_rod"),
                new ArchStyle("ender_shrine", "obsidian", "purpur_pillar",
                        "end_stone_bricks", "end_stone_bricks", "iron_door", "end_rod")));
        BY_FACTION.put(INDEPENDENT_CLAN, List.of(
                HOMESTEAD, SOD_HOUSE, ANDESITE_WORKS, SALVAGE_YARD));
    }

    private ArchStyles() {
    }

    /** Styles of a faction; unknown ids fall back to the independent palette. */
    public static List<ArchStyle> of(String factionId) {
        List<ArchStyle> styles = BY_FACTION.get(factionId);
        return styles == null ? BY_FACTION.get(INDEPENDENT_CLAN) : styles;
    }

    @Nullable
    public static ArchStyle byId(String styleId) {
        for (List<ArchStyle> styles : BY_FACTION.values()) {
            for (ArchStyle s : styles) {
                if (s.id().equals(styleId)) {
                    return s;
                }
            }
        }
        return null;
    }

    public static List<String> presetFactions() {
        return List.copyOf(BY_FACTION.keySet());
    }
}
