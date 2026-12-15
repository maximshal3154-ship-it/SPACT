package dev.factions.war.build;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Procedural blueprints built from vanilla blocks only (spec 2, 11).
 *
 * Town hall (7x6): plank floor, log corners, plank walls with a door, full
 * plank roof, a crafting table and torches — the center of a village.
 *
 * Castle (9x9): cobblestone floor, perimeter walls with a walkway ring,
 * corner towers with torches, a front door, and a dug-out 5x5 basement with a
 * chest in the middle — the treasury (spec 8.4). The basement is physically
 * excavated by builders; the stone drops are real items carried to storage.
 */
public final class Blueprints {

    public static final String TOWNHALL = "townhall";
    public static final String CASTLE = "castle";

    private static final String PLANKS = "minecraft:oak_planks";
    private static final String LOG = "minecraft:spruce_log";
    private static final String COBBLE = "minecraft:cobblestone";
    private static final String DOOR = "minecraft:oak_door";
    private static final String TORCH = "minecraft:torch";
    private static final String CRAFTING_TABLE = "minecraft:crafting_table";
    private static final String CHEST = "minecraft:chest";
    private static final String LADDER = "minecraft:ladder";

    private Blueprints() {
    }

    public static Blueprint byName(String type) {
        if (type == null) {
            return null;
        }
        if (type.contains("@")) {
            return StyledBlueprints.parse(type);
        }
        return switch (type.toLowerCase()) {
            case CASTLE -> castle();
            case TOWNHALL -> townhall();
            default -> null;
        };
    }

    /** Town hall: 7 wide (x 0..6), 6 deep (z 0..5), floor at rel y=0. */
    public static Blueprint townhall() {
        List<Blueprint.Placement> list = new ArrayList<>();
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 6; z++) {
                list.add(new Blueprint.Placement(new BlockPos(x, 0, z), PLANKS));
            }
        }
        for (int y = 1; y <= 3; y++) {
            list.add(new Blueprint.Placement(new BlockPos(0, y, 0), LOG));
            list.add(new Blueprint.Placement(new BlockPos(6, y, 0), LOG));
            list.add(new Blueprint.Placement(new BlockPos(0, y, 5), LOG));
            list.add(new Blueprint.Placement(new BlockPos(6, y, 5), LOG));
        }
        for (int y = 1; y <= 2; y++) {
            for (int x = 0; x < 7; x++) {
                for (int z = 0; z < 6; z++) {
                    boolean edge = x == 0 || x == 6 || z == 0 || z == 5;
                    boolean corner = (x == 0 || x == 6) && (z == 0 || z == 5);
                    boolean door = x == 3 && z == 0;
                    if (edge && !corner && !door) {
                        list.add(new Blueprint.Placement(new BlockPos(x, y, z), PLANKS));
                    }
                }
            }
        }
        list.add(new Blueprint.Placement(new BlockPos(3, 1, 0), DOOR));
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 6; z++) {
                list.add(new Blueprint.Placement(new BlockPos(x, 4, z), PLANKS));
            }
        }
        list.add(new Blueprint.Placement(new BlockPos(2, 1, 3), CRAFTING_TABLE));
        list.add(new Blueprint.Placement(new BlockPos(1, 1, 1), TORCH));
        list.add(new Blueprint.Placement(new BlockPos(5, 1, 1), TORCH));
        list.add(new Blueprint.Placement(new BlockPos(1, 1, 4), TORCH));
        list.add(new Blueprint.Placement(new BlockPos(5, 1, 4), TORCH));
        return new Blueprint(TOWNHALL, list, null);
    }

    /**
     * Castle: 9x9 (x 0..8, z 0..8), floor at rel y=0, basement 5x5 down to
     * rel y=-3 with the treasury chest at its center. A ladder shaft with an
     * open floor hatch at (6, 0, 6) keeps the basement reachable.
     */
    public static Blueprint castle() {
        List<Blueprint.Placement> list = new ArrayList<>();
        for (int x = 2; x <= 6; x++) {
            for (int z = 2; z <= 6; z++) {
                list.add(new Blueprint.Placement(new BlockPos(x, -3, z), COBBLE));
            }
        }
        for (int y = -2; y <= -1; y++) {
            for (int x = 2; x <= 6; x++) {
                for (int z = 2; z <= 6; z++) {
                    boolean edge = x == 2 || x == 6 || z == 2 || z == 6;
                    boolean shaft = x == 6 && z == 6;
                    if (edge && !shaft) {
                        list.add(new Blueprint.Placement(new BlockPos(x, y, z), COBBLE));
                    }
                }
            }
        }
        list.add(new Blueprint.Placement(new BlockPos(4, -2, 4), CHEST));
        list.add(new Blueprint.Placement(new BlockPos(6, -2, 6), LADDER));
        list.add(new Blueprint.Placement(new BlockPos(6, -1, 6), LADDER));
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean hatch = x == 6 && z == 6;
                if (!hatch) {
                    list.add(new Blueprint.Placement(new BlockPos(x, 0, z), COBBLE));
                }
            }
        }
        for (int y = 1; y <= 2; y++) {
            for (int x = 0; x <= 8; x++) {
                for (int z = 0; z <= 8; z++) {
                    boolean edge = x == 0 || x == 8 || z == 0 || z == 8;
                    boolean door = x == 4 && z == 0;
                    if (edge && !door) {
                        list.add(new Blueprint.Placement(new BlockPos(x, y, z), COBBLE));
                    }
                }
            }
        }
        for (int x = 0; x <= 8; x++) {
            for (int z = 0; z <= 8; z++) {
                boolean edge = x == 0 || x == 8 || z == 0 || z == 8;
                if (edge) {
                    list.add(new Blueprint.Placement(new BlockPos(x, 3, z), COBBLE));
                }
            }
        }
        for (int[] c : new int[][]{{0, 0}, {8, 0}, {0, 8}, {8, 8}}) {
            list.add(new Blueprint.Placement(new BlockPos(c[0], 4, c[1]), COBBLE));
            list.add(new Blueprint.Placement(new BlockPos(c[0], 5, c[1]), TORCH));
        }
        List<BlockPos> digs = new ArrayList<>();
        for (int y = -1; y >= -2; y--) {
            for (int x = 3; x <= 5; x++) {
                for (int z = 3; z <= 5; z++) {
                    digs.add(new BlockPos(x, y, z));
                }
            }
        }
        digs.add(new BlockPos(6, 0, 6));
        return new Blueprint(CASTLE, list, digs, new BlockPos(4, -2, 4));
    }

    /** True when the builder must excavate this placement instead of setting it. */
    public static boolean isBelowGround(Blueprint.Placement p) {
        return p.rel().getY() < 0;
    }

    @Nullable
    public static Blueprint blueprintOf(String type) {
        return byName(type);
    }
}
