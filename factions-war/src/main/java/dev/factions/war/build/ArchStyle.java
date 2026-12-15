package dev.factions.war.build;

/**
 * One faction architecture (stage 19, spec 11.3): a palette of real vanilla
 * blocks used by every styled building of the faction. Each preset faction
 * owns four styles so its village mixes visually distinct architectures.
 */
public record ArchStyle(String id, String wall, String accent, String floor,
                        String roof, String door, String light) {

    public ArchStyle {
        id = require(id, "id");
        wall = vanilla(wall, "wall");
        accent = vanilla(accent, "accent");
        floor = vanilla(floor, "floor");
        roof = vanilla(roof, "roof");
        door = vanilla(door, "door");
        light = vanilla(light, "light");
    }

    private static String vanilla(String blockId, String field) {
        String v = require(blockId, field);
        if (!v.startsWith("minecraft:")) {
            v = "minecraft:" + v;
        }
        return v;
    }

    private static String require(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("style " + field + " must not be blank");
        }
        return value.trim();
    }
}
