package dev.factions.war.work;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.scout.ScoutIntel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Scout work session (stage 20.3): physically walks to unexplored chunks,
 * marks them explored for the whole civilization, records foreign storages
 * and hostile-creature danger areas. No virtual map knowledge — only what the
 * scout actually saw on arrival.
 */
public class ScoutSession implements WorkSession {

    private enum Phase { PICK, GO, RECORD, IDLE }

    /** Scouting range from the faction anchor, in chunks. */
    public static final int RANGE_CHUNKS = 12;
    private static final int DANGER_RADIUS_CHUNKS = 1;

    private Phase phase = Phase.PICK;
    @Nullable
    private BlockPos target;
    private int idleTicks;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        switch (phase) {
            case PICK -> pick(level, mob, worldData);
            case GO -> go(mob, level, worldData);
            case RECORD -> record(server, level, mob, worldData, profile);
            case IDLE -> {
                if (++idleTicks >= 20) {
                    idleTicks = 0;
                    phase = Phase.PICK;
                }
            }
        }
    }

    private void pick(ServerLevel level, Mob mob, FactionWorldData worldData) {
        ScoutIntel intel = worldData.scoutIntel();
        BlockPos anchor = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (anchor == null) {
            anchor = mob.blockPosition();
        }
        int cx = anchor.getX() >> 4, cz = anchor.getZ() >> 4;
        List<int[]> candidates = new ArrayList<>();
        for (int dx = -RANGE_CHUNKS; dx <= RANGE_CHUNKS; dx++) {
            for (int dz = -RANGE_CHUNKS; dz <= RANGE_CHUNKS; dz++) {
                candidates.add(new int[]{cx + dx, cz + dz});
            }
        }
        String dim = level.dimension().location().toString();
        int[] next = ScoutIntel.nextTarget(candidates, intel.exploredChunks(), dim,
                intel.dangers(), cx, cz, DANGER_RADIUS_CHUNKS);
        if (next == null) {
            phase = Phase.IDLE;
            return;
        }
        // Head for the chunk centre at surface height.
        int px = (next[0] << 4) + 8, pz = (next[1] << 4) + 8;
        int py = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, px, pz);
        target = new BlockPos(px, py, pz);
        phase = Phase.GO;
    }

    private void go(Mob mob, ServerLevel level, FactionWorldData worldData) {
        if (target == null) {
            phase = Phase.PICK;
            return;
        }
        double dist = Math.sqrt(target.distSqr(mob.blockPosition()));
        if (dist <= 12.0) {
            phase = Phase.RECORD;
            return;
        }
        mob.getNavigation().moveTo(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5, 1.15);
    }

    private void record(MinecraftServer server, ServerLevel level, Mob mob,
                        FactionWorldData worldData, MemberProfile profile) {
        ScoutIntel intel = worldData.scoutIntel();
        String dim = level.dimension().location().toString();
        if (target == null) {
            phase = Phase.PICK;
            return;
        }
        intel.markExplored(dim, target.getX() >> 4, target.getZ() >> 4);

        // Discover foreign settlements within visual range of the scout.
        dev.factions.war.faction.FactionSaveData data =
                dev.factions.war.faction.FactionSaveData.get(server);
        for (dev.factions.war.faction.Faction other : data.factions().values()) {
            if (other.id().value().equals(profile.factionId())) {
                continue;
            }
            for (BlockPos storage : data.getOrCreateWorldData(other.id().value())
                    .storagesIn(level.dimension())) {
                if (storage.distSqr(target) < 48.0 * 48.0) {
                    intel.noteSettlement(other.id().value(), dim,
                            storage.getX(), storage.getY(), storage.getZ(), level.getGameTime());
                }
            }
        }

        // Record danger when hostiles are close.
        List<Monster> hostiles = level.getEntitiesOfClass(Monster.class,
                mob.getBoundingBox().inflate(16.0), Mob::isAlive);
        if (!hostiles.isEmpty()) {
            intel.noteDanger(dim, target.getX(), target.getY(), target.getZ(),
                    "hostiles", level.getGameTime());
        }
        profile.addSkill("scouting", 1);
        // Learn: successful scout episode.
        profile.memory().recordEpisode("scouting", true, 1.0f);
        target = null;
        phase = Phase.PICK;
    }


    @Override
    public String phaseDebug() {
        return phase.toString();
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return target;
    }
}
