package dev.factions.war.population;

import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;

import javax.annotation.Nullable;

/**
 * Housing scan (spec 16): finds real vanilla beds in the loaded world near
 * faction storages. A bed counts as free only if the world block exists and no
 * member has claimed it. Claims are per-faction world data and persist.
 */
public final class HousingManager {

    private HousingManager() {
    }

    /** First unclaimed vanilla bed block in the loaded world near the anchor. */
    @Nullable
    public static BlockPos findFreeBed(MinecraftServer server, FactionWorldData worldData,
                                       ServerLevel level, BlockPos near) {
        int r = dev.factions.war.config.FactionsWarConfig.HOUSING_SCAN_RADIUS.get();
        for (BlockPos pos : BlockPos.betweenClosed(
                near.offset(-r, -4, -r), near.offset(r, 4, r))) {
            if (level.getBlockState(pos).getBlock() instanceof BedBlock
                    && !worldData.isBedClaimed(level.dimension(), pos)) {
                return pos.immutable();
            }
        }
        return null;
    }

    public static void claim(FactionWorldData worldData, ResourceKey<Level> dim,
                             BlockPos bed, java.util.UUID member) {
        worldData.claimBed(dim, bed, member);
    }
}
