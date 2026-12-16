package dev.factions.war.work;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Fisher work session (stage 20.6). Vanilla's {@code FishingHook} requires a
 * {@code Player} owner, so a villager cannot honestly fish with a rod. The
 * fisher instead physically harvests real sea resources — kelp and seagrass
 * in nearby water — and delivers the real drops to storage. Documented
 * limitation (STATUS.md): no rod fishing for NPCs.
 */
public class FisherSession implements WorkSession {

    private enum Phase { SCAN, GO, WORK, COLLECT, DELIVER }

    private Phase phase = Phase.SCAN;
    @Nullable
    private BlockPos target;
    @Nullable
    private BlockPos anchor;
    private int scanX, scanZ;
    private int progress;
    private int stuckTicks;
    private int idleTicks;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        switch (phase) {
            case SCAN -> scan(level, mob);
            case GO -> go(mob);
            case WORK -> work(level, mob, profile);
            case COLLECT -> collect(level, mob, carried);
            case DELIVER -> deliver(server, level, mob, profile, carried, worldData);
        }
    }

    private static boolean isSeaPlant(BlockState state) {
        return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS);
    }

    private void scan(ServerLevel level, Mob mob) {
        if (anchor == null) {
            anchor = mob.blockPosition();
            scanX = -8;
            scanZ = -8;
        }
        int budget = 64;
        BlockPos base = anchor;
        while (budget-- > 0) {
            int x = base.getX() + scanX, z = base.getZ() + scanZ;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
            // Scan the water column for sea plants.
            FluidState topFluid = level.getFluidState(new BlockPos(x, top + 1, z));
            if (topFluid.is(FluidTags.WATER)) {
                for (int y = top + 1; y < top + 12; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (isSeaPlant(level.getBlockState(pos))) {
                        target = pos;
                        phase = Phase.GO;
                        advanceScan(17);
                        return;
                    }
                }
            }
            advanceScan(17);
        }
        if (++idleTicks >= 6) {
            idleTicks = 0;
            anchor = mob.blockPosition(); // re-anchor near current position
        }
    }

    private void advanceScan(int radius) {
        scanX++;
        if (scanX > radius) {
            scanX = -radius;
            scanZ++;
            if (scanZ > radius) {
                scanZ = -radius;
            }
        }
    }

    private void go(Mob mob) {
        if (target == null) {
            phase = Phase.SCAN;
            return;
        }
        double dist = Math.sqrt(target.distSqr(mob.blockPosition()));
        if (dist <= 4.0) {
            mob.getNavigation().stop();
            phase = Phase.WORK;
            progress = 0;
            return;
        }
        boolean moving = mob.getNavigation().moveTo(
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 1.0);
        if (!moving || mob.getNavigation().isDone()) {
            if (++stuckTicks >= 4) {
                stuckTicks = 0;
                target = null;
                phase = Phase.SCAN;
            }
        } else {
            stuckTicks = 0;
        }
    }

    private void work(ServerLevel level, Mob mob, MemberProfile profile) {
        if (target == null || !isSeaPlant(level.getBlockState(target))) {
            target = null;
            phase = Phase.SCAN;
            return;
        }
        if (target.distSqr(mob.blockPosition()) > 42.25) {
            phase = Phase.GO;
            return;
        }
        if (++progress < 4 + Math.max(0, (100 - profile.skill("fishing")) / 40)) {
            mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
            return;
        }
        progress = 0;
        level.destroyBlock(target, true, mob);
        profile.addSkill("fishing", 1);
        phase = Phase.COLLECT;
    }

    private void collect(ServerLevel level, Mob mob, List<ItemStack> carried) {
        List<net.minecraft.world.entity.item.ItemEntity> drops =
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        mob.getBoundingBox().inflate(3.0),
                        net.minecraft.world.entity.item.ItemEntity::isAlive);
        for (var drop : drops) {
            if (carried.size() >= dev.factions.war.config.FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
                break;
            }
            carried.add(drop.getItem().copy());
            drop.discard();
        }
        if (drops.isEmpty() && ++idleTicks >= 2) {
            idleTicks = 0;
            phase = carried.isEmpty() ? Phase.SCAN : Phase.DELIVER;
        }
    }

    private void deliver(MinecraftServer server, ServerLevel level, Mob mob,
                         MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (carried.isEmpty()) {
            phase = Phase.SCAN;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            GatherSession.dropCarried(level, mob, carried);
            phase = Phase.SCAN;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(),
                    storage.getZ() + 0.5, 1.1);
            return;
        }
        GatherSession.deliverCarried(server, level, mob, carried, worldData);
        profile.memory().recordEpisode("fishing", true, 1.5f);
        phase = Phase.SCAN;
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
