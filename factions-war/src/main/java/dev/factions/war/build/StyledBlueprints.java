package dev.factions.war.build;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Procedural blueprints styled by faction architecture (stage 19, spec 11.3):
 * houses, shops, barracks and forts each have four shape variants built from
 * the faction's {@link ArchStyle} palette, and a fortress wall ring surrounds
 * the settlement. Type names round-trip as {@code kind@styleId#variant} and
 * {@code wall@styleId}; everything stays vanilla-only (spec 2).
 */
public final class StyledBlueprints {

    public static final String HOUSE = "house";
    public static final String SHOP = "shop";
    public static final String BARRACKS = "barracks";
    public static final String FORT = "fort";
    public static final String WALL = "wall";

    public static final int VARIANTS = 4;
    public static final int WALL_RING = 19;

    private static final String AIR = "minecraft:air";

    private StyledBlueprints() {
    }

    public static boolean isStyledKind(String type) {
        return HOUSE.equals(type) || SHOP.equals(type) || BARRACKS.equals(type)
                || FORT.equals(type) || WALL.equals(type);
    }

    public static String typeName(String kind, ArchStyle style, int variant) {
        if (WALL.equals(kind)) {
            return kind + "@" + style.id();
        }
        return kind + "@" + style.id() + "#" + variant;
    }

    /** Parses {@code kind@styleId#variant} back into a blueprint. */
    @Nullable
    public static Blueprint parse(String type) {
        if (type == null || !type.contains("@")) {
            return null;
        }
        String[] parts = type.toLowerCase().split("@", 2);
        String kind = parts[0];
        String rest = parts[1];
        String styleId = rest;
        int variant = 0;
        if (rest.contains("#")) {
            String[] tail = rest.split("#", 2);
            styleId = tail[0];
            try {
                variant = Integer.parseInt(tail[1].trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (!isStyledKind(kind)) {
            return null;
        }
        ArchStyle style = ArchStyles.byId(styleId);
        if (style == null) {
            return null;
        }
        if (!WALL.equals(kind) && (variant < 0 || variant >= VARIANTS)) {
            variant = Math.floorMod(variant, VARIANTS);
        }
        return generate(kind, style, variant);
    }

    public static Blueprint generate(String kind, ArchStyle style, int variant) {
        return switch (kind) {
            case HOUSE -> house(style, variant);
            case SHOP -> shop(style, variant);
            case BARRACKS -> barracks(style, variant);
            case FORT -> fort(style, variant);
            case WALL -> wall(style);
            default -> throw new IllegalArgumentException("unknown styled kind: " + kind);
        };
    }

    // --- shapes ---------------------------------------------------------------

    private static final int[][] HOUSE_SHAPES = {{5, 4, 2}, {6, 5, 3}, {7, 5, 3}, {5, 5, 2}};
    private static final int[][] SHOP_SHAPES = {{6, 5, 2}, {7, 5, 3}, {6, 6, 3}, {8, 5, 3}};
    private static final int[][] BARRACKS_SHAPES = {{7, 5, 2}, {8, 6, 3}, {7, 6, 3}, {9, 6, 3}};
    private static final int[][] FORT_SHAPES = {{7, 7, 4}, {9, 9, 5}, {11, 9, 4}, {9, 11, 5}};

    private static Blueprint house(ArchStyle style, int variant) {
        int[] s = HOUSE_SHAPES[Math.floorMod(variant, VARIANTS)];
        Map<BlockPos, String> out = new LinkedHashMap<>();
        int w = s[0];
        int d = s[1];
        int h = s[2];
        room(out, style, w, d, h, false, false);
        return finish(typeName(HOUSE, style, variant), out);
    }

    private static Blueprint shop(ArchStyle style, int variant) {
        int[] s = SHOP_SHAPES[Math.floorMod(variant, VARIANTS)];
        Map<BlockPos, String> out = new LinkedHashMap<>();
        room(out, style, s[0], s[1], s[2], true, false);
        return finish(typeName(SHOP, style, variant), out);
    }

    private static Blueprint barracks(ArchStyle style, int variant) {
        int[] s = BARRACKS_SHAPES[Math.floorMod(variant, VARIANTS)];
        Map<BlockPos, String> out = new LinkedHashMap<>();
        room(out, style, s[0], s[1], s[2], false, true);
        return finish(typeName(BARRACKS, style, variant), out);
    }

    /**
     * Shared room body: floor, accent corners, walls with a door and sparse
     * windows, flat roof, interior lights, and optional shop counter or
     * barracks bunks.
     */
    private static void room(Map<BlockPos, String> out, ArchStyle style,
                             int w, int d, int h, boolean counter, boolean bunks) {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                out.put(new BlockPos(x, 0, z), style.floor());
            }
        }
        for (int y = 1; y <= h; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
                    boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
                    if (corner) {
                        out.put(new BlockPos(x, y, z), style.accent());
                        continue;
                    }
                    if (!edge) {
                        continue;
                    }
                    boolean door = z == 0 && x == w / 2 && y <= 2;
                    boolean window = y == 2 && h >= 3 && (x % 3 == 1) && !door
                            && (z == 0 || z == d - 1 || x == w - 1);
                    if (door) {
                        out.put(new BlockPos(x, y, z), style.door());
                    } else if (window) {
                        out.put(new BlockPos(x, y, z), "minecraft:glass");
                    } else {
                        out.put(new BlockPos(x, y, z), style.wall());
                    }
                }
            }
        }
        int roofY = h + 1;
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                out.put(new BlockPos(x, roofY, z), style.roof());
            }
        }
        out.put(new BlockPos(1, 1, 1), style.light());
        if (w >= 6 && d >= 5) {
            out.put(new BlockPos(w - 2, 1, d - 2), style.light());
        }
        if (counter) {
            out.put(new BlockPos(1, 1, d - 2), "minecraft:chest");
            out.put(new BlockPos(2, 1, d - 2), "minecraft:barrel");
            out.put(new BlockPos(3, 1, d - 2), "minecraft:crafting_table");
        }
        if (bunks) {
            for (int z = 1; z <= d - 2; z += 2) {
                out.put(new BlockPos(1, 1, z), "minecraft:hay_block");
                out.put(new BlockPos(1, 2, z), "minecraft:hay_block");
            }
            out.put(new BlockPos(w - 2, 1, d - 2), "minecraft:chest");
            out.put(new BlockPos(w - 2, 1, d - 3), "minecraft:crafting_table");
        } else {
            out.put(new BlockPos(w - 2, 1, d - 2), "minecraft:chest");
            out.put(new BlockPos(1, 1, d - 2), "minecraft:crafting_table");
        }
    }

    /** Fort: battlements, corner towers +2 high, a gate, a supply chest. */
    private static Blueprint fort(ArchStyle style, int variant) {
        int[] s = FORT_SHAPES[Math.floorMod(variant, VARIANTS)];
        int w = s[0];
        int d = s[1];
        int h = s[2];
        Map<BlockPos, String> out = new LinkedHashMap<>();
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                out.put(new BlockPos(x, 0, z), style.floor());
            }
        }
        int gateX = w / 2;
        for (int y = 1; y <= h; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
                    if (!edge) {
                        continue;
                    }
                    boolean gate = z == 0 && (x == gateX || x == gateX - 1 || x == gateX + 1)
                            && y <= 2;
                    if (gate) {
                        continue;
                    }
                    out.put(new BlockPos(x, y, z), style.wall());
                }
            }
        }
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
                if (edge && (x + z) % 2 == 0) {
                    out.put(new BlockPos(x, h + 1, z), style.wall());
                }
            }
        }
        int towerTop = h + 2;
        int[][] corners = {{0, 0}, {w - 1, 0}, {0, d - 1}, {w - 1, d - 1}};
        for (int[] c : corners) {
            for (int y = h + 1; y <= towerTop; y++) {
                for (int dx = -1; dx <= 0; dx++) {
                    for (int dz = -1; dz <= 0; dz++) {
                        int tx = Math.min(w - 1, Math.max(0, c[0] + dx));
                        int tz = Math.min(d - 1, Math.max(0, c[1] + dz));
                        out.put(new BlockPos(tx, y, tz), y == towerTop
                                ? style.accent() : style.wall());
                    }
                }
            }
            out.put(new BlockPos(Math.min(w - 1, Math.max(0, c[0])), towerTop + 1,
                    Math.min(d - 1, Math.max(0, c[1]))), style.light());
        }
        out.put(new BlockPos(w / 2, 1, d / 2), "minecraft:chest");
        out.put(new BlockPos(w / 2 + 1, 1, d / 2), "minecraft:crafting_table");
        return finish(typeName(FORT, style, variant), out);
    }

    /**
     * Fortress wall: 19x19 ring around the settlement anchor (user request),
     * 3-high walls with battlements, a 3-wide south gate, gate posts and four
     * corner towers with lights.
     */
    private static Blueprint wall(ArchStyle style) {
        int r = WALL_RING - 1;
        Map<BlockPos, String> out = new LinkedHashMap<>();
        int gateFrom = 8;
        int gateTo = 10;
        for (int x = 0; x <= r; x++) {
            for (int z = 0; z <= r; z++) {
                boolean ring = x == 0 || x == r || z == 0 || z == r;
                if (!ring) {
                    continue;
                }
                out.put(new BlockPos(x, 0, z), style.floor());
                boolean gate = z == 0 && x >= gateFrom && x <= gateTo;
                if (!gate) {
                    for (int y = 1; y <= 3; y++) {
                        out.put(new BlockPos(x, y, z), style.wall());
                    }
                    if ((x + z) % 2 == 0) {
                        out.put(new BlockPos(x, 4, z), style.wall());
                    }
                }
            }
        }
        for (int gx : new int[]{gateFrom - 1, gateTo + 1}) {
            out.put(new BlockPos(gx, 4, 0), style.accent());
            out.put(new BlockPos(gx, 5, 0), style.accent());
        }
        int[][] towers = {{0, 0}, {r, 0}, {0, r}, {r, r}};
        for (int[] t : towers) {
            for (int dx = 0; dx <= 2; dx++) {
                for (int dz = 0; dz <= 2; dz++) {
                    int tx = Math.min(r, t[0] + dx);
                    int tz = Math.min(r, t[1] + dz);
                    for (int y = 1; y <= 4; y++) {
                        out.put(new BlockPos(tx, y, tz), style.wall());
                    }
                    out.put(new BlockPos(tx, 5, tz), style.accent());
                }
            }
            int lx = Math.min(r, t[0] + 1);
            int lz = Math.min(r, t[1] + 1);
            out.put(new BlockPos(lx, 6, lz), style.light());
        }
        return finish(typeName(WALL, style, 0), out);
    }

    /** Converts the ordered, deduped placement map into a Blueprint. */
    private static Blueprint finish(String name, Map<BlockPos, String> out) {
        List<Blueprint.Placement> placements = out.entrySet().stream()
                .map(e -> new Blueprint.Placement(e.getKey(), e.getValue()))
                .toList();
        return new Blueprint(name, placements, null);
    }
}
