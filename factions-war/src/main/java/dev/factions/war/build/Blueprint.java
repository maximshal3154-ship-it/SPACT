package dev.factions.war.build;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A building plan (spec 11.1): an ordered list of real vanilla block
 * placements relative to an origin position, plus the material cost derived
 * from that list. Pure data, unit-tested; nothing here touches the world.
 * Placements are sorted by y, then x, then z so builders work bottom-up.
 * {@code excavation} lists cells that must be dug out first (basement rooms,
 * hatch shafts), ordered top-down so the dig progresses downward.
 */
public record Blueprint(
        String name,
        List<Placement> placements,
        List<BlockPos> excavation,
        Map<String, Integer> costs,
        @Nullable BlockPos treasuryChestRel) {

    /** One block to set at {@code rel} offset from the site origin. */
    public record Placement(BlockPos rel, String blockId) {
    }

    /** Convenience constructor: no excavation, costs derived from placements. */
    public Blueprint(String name, List<Placement> placements,
                     @Nullable BlockPos treasuryChestRel) {
        this(name, placements, List.of(), treasuryChestRel);
    }

    public Blueprint(String name, List<Placement> placements, List<BlockPos> excavation,
                     @Nullable BlockPos treasuryChestRel) {
        this(name, placements, excavation, Map.of(), treasuryChestRel);
    }

    public Blueprint(String name, List<Placement> placements, List<BlockPos> excavation,
                     Map<String, Integer> costs, @Nullable BlockPos treasuryChestRel) {
        this.name = name;
        List<Placement> sorted = new ArrayList<>(placements);
        sorted.sort(Comparator
                .comparingInt((Placement p) -> p.rel().getY())
                .thenComparingInt(p -> p.rel().getX())
                .thenComparingInt(p -> p.rel().getZ()));
        this.placements = List.copyOf(sorted);
        List<BlockPos> digs = new ArrayList<>(excavation);
        digs.sort(Comparator
                .comparingInt((BlockPos p) -> p.getY()).reversed()
                .thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
        this.excavation = List.copyOf(digs);
        Map<String, Integer> counted = new LinkedHashMap<>();
        for (Placement p : this.placements) {
            counted.merge(p.blockId(), 1, Integer::sum);
        }
        this.costs = Map.copyOf(counted);
        this.treasuryChestRel = treasuryChestRel;
    }

    public int size() {
        return placements.size();
    }
}
