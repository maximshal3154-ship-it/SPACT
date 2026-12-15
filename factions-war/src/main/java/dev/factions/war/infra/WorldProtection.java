package dev.factions.war.infra;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * World protection (spec 24.2, 35): NPCs must not break player-built stuff.
 * A full ownership model is not available for arbitrary vanilla blocks, so a
 * conservative heuristic marks a log as part of a building when any of its six
 * neighbours is a man-made block (not air, not a log, not leaves, not natural
 * terrain). Lumberjacks skip such logs; everything else stays untouched.
 */
public final class WorldProtection {

    /** Classification of one block, pure so tests never touch registries. */
    public record BlockFacts(boolean air, boolean log, boolean leaves, boolean natural) {
    }

    private WorldProtection() {
    }

    public static BlockFacts factsOf(BlockState state) {
        Block block = state.getBlock();
        return new BlockFacts(state.isAir(), state.is(BlockTags.LOGS),
                state.is(BlockTags.LEAVES), RoadManager.isNatural(block));
    }

    public static boolean isManMade(BlockFacts facts) {
        return !facts.air() && !facts.log() && !facts.leaves() && !facts.natural();
    }

    /** True when any neighbour block is man-made (the log is part of a build). */
    public static boolean hasManMadeNeighbour(BlockFacts... neighbours) {
        for (BlockFacts n : neighbours) {
            if (isManMade(n)) {
                return true;
            }
        }
        return false;
    }

    /** Pure decision core: self must be a log and sit next to man-made work. */
    public static boolean protectedLog(boolean selfIsLog, BlockFacts... neighbours) {
        return selfIsLog && hasManMadeNeighbour(neighbours);
    }

    public static boolean protectedAt(ServerLevel level, BlockPos pos) {
        BlockState self = level.getBlockState(pos);
        if (!self.is(BlockTags.LOGS)) {
            return false;
        }
        List<BlockFacts> neighbours = new ArrayList<>(6);
        for (BlockPos n : new BlockPos[]{pos.above(), pos.below(),
                pos.north(), pos.south(), pos.east(), pos.west()}) {
            if (!level.isLoaded(n)) {
                continue;
            }
            neighbours.add(factsOf(level.getBlockState(n)));
        }
        return hasManMadeNeighbour(neighbours.toArray(new BlockFacts[0]));
    }
}
