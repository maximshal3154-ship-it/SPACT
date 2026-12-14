package dev.factions.war.work;

import dev.factions.war.build.Blueprint;
import dev.factions.war.build.Blueprints;
import dev.factions.war.build.ConstructionManager;
import dev.factions.war.build.ConstructionSite;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.sim.NpcBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builder work (spec 6, 7.4, 11.2): physically raises a blueprint block by
 * block. Materials are withdrawn from real faction storage (nothing is
 * conjured), blocks are set only into air/replaceable positions, and basement
 * excavation breaks real blocks with a real pickaxe whose drops are picked up
 * and carried to storage. Builders never break foreign blocks: occupied
 * above-ground positions are skipped, digging happens only inside the site.
 */
public class BuildSession implements WorkSession {

    private static final org.slf4j.Logger LOG =
            com.mojang.logging.LogUtils.getLogger();

    public enum Phase { PLAN, TAKE, GO, EXCAVATE, PLACE, DIG, COLLECT, DELIVER, DONE, IDLE }

    /** Placement/dig reach (spec 34 keeps this modest). */
    private static final double REACH_SQ = 36.0;
    private static final int PLACEMENTS_PER_TICK = 8;
    private static final String SKILL = "building";

    private Phase phase = Phase.PLAN;
    @Nullable
    private BlockPos navGoal;
    @Nullable
    private ConstructionSite site;
    @Nullable
    private Blueprint blueprint;
    @Nullable
    private BlockPos target;
    private int digProgress;
    private int stuckTicks;
    private int idleTicks;

    @Override
    public String phaseDebug() {
        return phase.toString();
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return target;
    }

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        switch (phase) {
            case PLAN -> doPlan(level, mob, carried, worldData);
            case TAKE -> doTake(server, level, mob, carried, worldData);
            case GO -> doGo(mob);
            case EXCAVATE -> doExcavate(level, mob);
            case PLACE -> doPlace(level, mob, profile, carried, worldData);
            case DIG -> doDig(level, mob, profile, carried, worldData);
            case COLLECT -> doCollect(level, mob, carried, worldData);
            case DELIVER -> doDeliver(server, level, mob, carried, worldData);
            case DONE -> doDone(server, worldData);
            case IDLE -> doIdle(mob);
        }
    }

    // --- PLAN ----------------------------------------------------------------

    private void doPlan(ServerLevel level, Mob mob, List<ItemStack> carried,
                        FactionWorldData worldData) {
        if (site != null && !site.done()) {
            blueprint = Blueprints.byName(site.type());
            if (blueprint == null || site.nextIndex() >= blueprint.size()) {
                phase = Phase.DONE;
                return;
            }
            if (hasUnneededItems(carried)) {
                phase = Phase.DELIVER;
                return;
            }
            if (site.digIndex() < blueprint.excavation().size()) {
                phase = Phase.EXCAVATE;
                return;
            }
            if (currentPositionWithinReach(mob)) {
                phase = Phase.PLACE;
                return;
            }
            target = currentWorldPos();
            boolean needTool = needsPickaxe(carried) && !hasPickaxe(mob);
            debug(mob, "plan type=" + site.type() + " next=" + site.nextIndex()
                    + " target=" + target + " needTool=" + needTool);
            phase = needTool ? Phase.TAKE : Phase.GO;
            return;
        }
        ConstructionSite best = null;
        double bestDist = Double.MAX_VALUE;
        for (ConstructionSite s : worldData.activeSites()) {
            if (!s.dimension().equals(level.dimension())) {
                continue;
            }
            double d = s.origin().distSqr(mob.blockPosition());
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        if (best == null) {
            phase = Phase.IDLE;
            return;
        }
        site = best;
        blueprint = Blueprints.byName(site.type());
        target = null;
    }

    @Nullable
    private BlockPos currentWorldPos() {
        if (site == null || blueprint == null || site.nextIndex() >= blueprint.size()) {
            return null;
        }
        return site.origin().offset(blueprint.placements().get(site.nextIndex()).rel());
    }

    private boolean currentPositionWithinReach(Mob mob) {
        BlockPos pos = currentWorldPos();
        return pos != null && pos.distSqr(mob.blockPosition()) <= REACH_SQ;
    }

    /**
     * Builders carry only what the site still needs; anything else (dig loot,
     * leftovers from a finished project) goes back to storage first.
     */
    private boolean hasUnneededItems(List<ItemStack> carried) {
        if (carried.isEmpty() || site == null || blueprint == null) {
            return false;
        }
        Map<String, Integer> needed = neededMaterials();
        for (ItemStack s : carried) {
            if (!s.isEmpty() && !needed.containsKey(NpcBrain.itemIdOf(s))) {
                return true;
            }
        }
        return false;
    }

    private boolean needsPickaxe(List<ItemStack> carried) {
        if (site == null || blueprint == null) {
            return false;
        }
        if (site.digIndex() < blueprint.excavation().size()) {
            return true;
        }
        for (int i = site.nextIndex(); i < blueprint.size(); i++) {
            if (Blueprints.isBelowGround(blueprint.placements().get(i))) {
                return true;
            }
        }
        return false;
    }

    // --- TAKE ----------------------------------------------------------------

    private void doTake(MinecraftServer server, ServerLevel level, Mob mob,
                        List<ItemStack> carried, FactionWorldData worldData) {
        if (carried.size() >= FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
            phase = Phase.DELIVER;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        debug(mob, "take enter storage=" + storage + " dim=" + level.dimension().location());
        if (storage == null) {
            phase = Phase.IDLE;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 25.0) {
            navigateToStorage(mob, storage);
            if (++stuckTicks >= 100) {
                stuckTicks = 0;
                phase = Phase.IDLE;
            }
            return;
        }
        stuckTicks = 0;
        int stackLimit = FactionsWarConfig.CARRY_STACK_LIMIT.get();
        Map<String, Integer> needed = neededMaterials();
        Map<String, Integer> have = carriedCounts(carried);
        debug(mob, "take needed=" + needed + " have=" + have);
        boolean tookAny = false;
        for (Map.Entry<String, Integer> e : needed.entrySet()) {
            int missing = e.getValue() - have.getOrDefault(e.getKey(), 0);
            while (missing > 0 && carried.size() < stackLimit) {
                ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                        mob.blockPosition(), s -> NpcBrain.itemIdOf(s).equals(e.getKey()),
                        Math.min(missing, 64));
                if (taken == null) {
                    debug(mob, "take miss " + e.getKey());
                    break;
                }
                debug(mob, "take got " + e.getKey() + " x" + taken.getCount());
                carried.add(taken);
                missing -= taken.getCount();
                tookAny = true;
            }
        }
        if (needsPickaxe(carried) && !hasPickaxe(mob)) {
            ItemStack pick = StorageManager.withdraw(server, worldData, level.dimension(),
                    mob.blockPosition(), s -> s.getItem() instanceof PickaxeItem, 1);
            if (pick != null) {
                mob.setItemInHand(InteractionHand.MAIN_HAND, pick);
            }
        }
        if (!tookAny && missingSomething(needed, carriedCounts(carried))) {
            phase = Phase.IDLE;
            return;
        }
        phase = Phase.PLAN;
    }

    private Map<String, Integer> neededMaterials() {
        Map<String, Integer> needed = new HashMap<>();
        if (blueprint == null || site == null) {
            return needed;
        }
        for (int i = site.nextIndex(); i < blueprint.size(); i++) {
            needed.merge(blueprint.placements().get(i).blockId(), 1, Integer::sum);
        }
        return needed;
    }

    private static Map<String, Integer> carriedCounts(List<ItemStack> carried) {
        Map<String, Integer> counts = new HashMap<>();
        for (ItemStack s : carried) {
            counts.merge(NpcBrain.itemIdOf(s), s.getCount(), Integer::sum);
        }
        return counts;
    }

    private static boolean missingSomething(Map<String, Integer> needed,
                                            Map<String, Integer> have) {
        for (Map.Entry<String, Integer> e : needed.entrySet()) {
            if (have.getOrDefault(e.getKey(), 0) < e.getValue()) {
                return true;
            }
        }
        return false;
    }

    // --- GO ------------------------------------------------------------------

    private void doGo(Mob mob) {
        BlockPos pos = currentWorldPos();
        if (pos == null) {
            phase = Phase.DONE;
            return;
        }
        target = pos;
        if (pos.distSqr(mob.blockPosition()) <= REACH_SQ) {
            mob.getNavigation().stop();
            navGoal = null;
            phase = Phase.PLACE;
            return;
        }
        if ((goDebugTicks++ % 20) == 0) {
            debug(mob, "go dest=" + pos);
        }
        navigateToward(mob, pos);
    }

    private int goDebugTicks;

    /**
     * Walks toward a work cell. Underground cells cannot be walked into, so
     * when the destination is well below the mob the navigation aims at the
     * same column at the mob's own level: the builder works from above.
     */
    private void navigateToward(Mob mob, BlockPos dest) {
        BlockPos nav = dest;
        if (dest.getY() < mob.blockPosition().getY()) {
            nav = new BlockPos(dest.getX(), mob.blockPosition().getY(), dest.getZ());
        }
        if (mob.level() instanceof ServerLevel level && !standable(level, nav)) {
            BlockPos alt = nearestStandableNeighbor(level, nav, mob.blockPosition());
            if (alt != null) {
                nav = alt;
            }
        }
        double distNow = dest.distSqr(mob.blockPosition());
        if (distNow <= GREEDY_SQ) {
            if (mob.getNavigation().isDone()) {
                greedyHop(mob, dest);
            }
            watchProgress(mob, dest);
            return;
        }
        boolean moving = navigate(mob, nav);
        if (!moving) {
            moving = tryNeighbor(mob, nav);
        }
        if (!moving) {
            greedyHop(mob, dest);
        }
        double dist = dest.distSqr(mob.blockPosition());
        watchProgress(mob, dest, moving);
    }

    /** Watchdog: resets pathing when the mob stops closing in on the target. */
    private void watchProgress(Mob mob, BlockPos dest) {
        watchProgress(mob, dest, true);
    }

    private void watchProgress(Mob mob, BlockPos dest, boolean moving) {
        double dist = dest.distSqr(mob.blockPosition());
        if (dist < bestGoDist - 0.25) {
            bestGoDist = dist;
            goWatch = 0;
            goStrikes = 0;
        } else if (++goWatch >= 20) {
            goWatch = 0;
            debug(mob, "go watchdog re-path");
            mob.getNavigation().stop();
            navGoal = null;
        }
        if (!moving || (mob.getNavigation().isDone()
                && dest.distSqr(mob.blockPosition()) > REACH_SQ)) {
            if (++stuckTicks >= 30) {
                stuckTicks = 0;
                debug(mob, "go stuck");
                phase = Phase.IDLE;
            }
        } else {
            stuckTicks = 0;
        }
    }

    private static final double GREEDY_SQ = 144.0;

    private double bestGoDist = Double.MAX_VALUE;
    private int goWatch;
    private int goStrikes;

    /**
     * Last-resort approach when pathfinding keeps failing: walk one or two
     * blocks straight toward the destination per pass until within reach.
     */
    private void greedyHop(Mob mob, BlockPos dest) {
        mob.getNavigation().stop();
        navGoal = null;
        double dx = dest.getX() + 0.5 - mob.getX();
        double dz = dest.getZ() + 0.5 - mob.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.5) {
            return;
        }
        double step = Math.min(2.0, len);
        double tx = mob.getX() + dx / len * step;
        double tz = mob.getZ() + dz / len * step;
        if (mob.level() instanceof ServerLevel level) {
            BlockPos feet = BlockPos.containing(tx, mob.getY(), tz);
            BlockPos landed = null;
            for (int dy = 1; dy >= -2; dy--) {
                BlockPos candidate = feet.offset(0, dy, 0);
                if (standable(level, candidate)) {
                    landed = candidate;
                    break;
                }
            }
            if (landed != null) {
                mob.getNavigation().moveTo(landed.getX() + 0.5, landed.getY(),
                        landed.getZ() + 0.5, 1.1);
                return;
            }
        }
        mob.getNavigation().moveTo(tx, mob.getY(), tz, 1.1);
    }

    /** True when a mob could stand with its feet in this block. */
    private static boolean standable(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
    }

    /** Nearest standable horizontal neighbor of a column (8 surrounding cells). */
    @Nullable
    private static BlockPos nearestStandableNeighbor(ServerLevel level, BlockPos center,
                                                     BlockPos from) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos candidate = center.offset(dx, 0, dz);
                if (!standable(level, candidate)) {
                    continue;
                }
                double d = candidate.distSqr(from);
                if (d < bestDist) {
                    bestDist = d;
                    best = candidate;
                }
            }
        }
        return best;
    }

    // --- EXCAVATE (dig out rooms and shafts before placements) ---------------

    private void doExcavate(ServerLevel level, Mob mob) {
        if (site == null || blueprint == null || site.done()
                || site.digIndex() >= blueprint.excavation().size()) {
            phase = Phase.PLAN;
            return;
        }
        BlockPos cell = site.origin().offset(blueprint.excavation().get(site.digIndex()));
        BlockState existing = level.getBlockState(cell);
        if (existing.isAir() || existing.canBeReplaced()) {
            site.advanceDig();
            return;
        }
        target = cell;
        if (cell.distSqr(mob.blockPosition()) > REACH_SQ) {
            navigateToward(mob, cell);
            return;
        }
        phase = Phase.DIG;
    }

    /**
     * Starts navigation once and lets the mob walk: this session ticks every
     * server tick, so re-issuing moveTo would cancel the path each tick. The
     * active path is kept only while it still leads to the same column.
     */
    private boolean navigate(Mob mob, BlockPos dest) {
        BlockPos key = new BlockPos(dest.getX(), 0, dest.getZ());
        if (navGoal != null && navGoal.equals(key) && !mob.getNavigation().isDone()) {
            BlockPos pathTarget = mob.getNavigation().getTargetPos();
            if (pathTarget != null && pathTarget.getX() == dest.getX()
                    && pathTarget.getZ() == dest.getZ()) {
                return true;
            }
        }
        navGoal = key;
        return mob.getNavigation().moveTo(dest.getX() + 0.5,
                mob.blockPosition().getY(), dest.getZ() + 0.5, 1.1);
    }

    /**
     * Walks toward a storage container: the container block itself is not
     * standable, so aim for its level-adjacent cells when the direct path
     * fails.
     */
    private void navigateToStorage(Mob mob, BlockPos storage) {
        boolean moving = navigate(mob, storage);
        if (!moving) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos candidate = storage.relative(dir);
                if (candidate.distSqr(mob.blockPosition()) < storage.distSqr(mob.blockPosition())) {
                    if (mob.getNavigation().moveTo(candidate.getX() + 0.5,
                            mob.blockPosition().getY(), candidate.getZ() + 0.5, 1.1)) {
                        return;
                    }
                }
            }
        }
    }

    /** Fallback: walk to a standable cell next to the target block. */
    private boolean tryNeighbor(Mob mob, BlockPos pos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = pos.relative(dir);
            if (candidate.distSqr(mob.blockPosition()) < pos.distSqr(mob.blockPosition())) {
                boolean moving = mob.getNavigation().moveTo(candidate.getX() + 0.5,
                        mob.blockPosition().getY(), candidate.getZ() + 0.5, 1.1);
                if (moving) {
                    return true;
                }
            }
        }
        return false;
    }

    // --- PLACE / DIG ---------------------------------------------------------

    private void doPlace(ServerLevel level, Mob mob, MemberProfile profile,
                         List<ItemStack> carried, FactionWorldData worldData) {
        if (site == null || blueprint == null || site.done()) {
            phase = site != null && site.done() ? Phase.DONE : Phase.PLAN;
            return;
        }
        int placed = 0;
        while (placed < PLACEMENTS_PER_TICK && site.nextIndex() < blueprint.size()) {
            Blueprint.Placement p = blueprint.placements().get(site.nextIndex());
            BlockPos pos = site.origin().offset(p.rel());
            if (pos.distSqr(mob.blockPosition()) > REACH_SQ) {
                phase = Phase.GO;
                return;
            }
            BlockState existing = level.getBlockState(pos);
            BlockState desired = desiredState(level, pos, p);
            if (existing == desired) {
                site.advance();
                placed++;
                continue;
            }
            boolean replaceable = existing.isAir() || existing.canBeReplaced();
            if (Blueprints.isBelowGround(p)) {
                if (!replaceable) {
                    if (!hasPickaxe(mob)) {
                        digProgress = 0;
                        phase = Phase.DIG;
                        return;
                    }
                    target = pos;
                    digProgress = 0;
                    phase = Phase.DIG;
                    return;
                }
            } else if (!replaceable) {
                site.advance();
                placed++;
                continue;
            }
            if (!takeCarriedMaterial(carried, p.blockId())) {
                phase = Phase.TAKE;
                return;
            }
            level.setBlock(pos, desired, 3);
            if (desired.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir()) {
                    level.setBlock(above, desired.setValue(
                            BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 3);
                }
            }
            profile.addSkill(SKILL, 1);
            site.advance();
            placed++;
        }
        if (site.nextIndex() >= blueprint.size()) {
            phase = Phase.DONE;
        } else if (carried.size() > FactionsWarConfig.CARRY_STACK_LIMIT.get() + 2) {
            phase = Phase.DELIVER;
        } else {
            phase = Phase.GO;
        }
    }

    private BlockState desiredState(ServerLevel level, BlockPos pos, Blueprint.Placement p) {
        Block block = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .get(net.minecraft.resources.ResourceLocation.parse(p.blockId()));
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            boolean upper = hasPlacementBelow(p);
            state = state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                    upper ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
            state = state.setValue(DoorBlock.FACING, facingTowardSiteCenter(p));
        } else if (state.hasProperty(LadderBlock.FACING)) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos neighbor = pos.relative(dir);
                if (!level.getBlockState(neighbor).isAir()) {
                    state = state.setValue(LadderBlock.FACING, dir.getOpposite());
                    break;
                }
            }
        }
        return state;
    }

    private boolean hasPlacementBelow(Blueprint.Placement p) {
        if (site == null || blueprint == null) {
            return false;
        }
        for (Blueprint.Placement other : blueprint.placements()) {
            if (other != p && other.blockId().equals(p.blockId())
                    && other.rel().getX() == p.rel().getX()
                    && other.rel().getY() == p.rel().getY() - 1
                    && other.rel().getZ() == p.rel().getZ()) {
                return true;
            }
        }
        return false;
    }

    private net.minecraft.core.Direction facingTowardSiteCenter(Blueprint.Placement p) {
        if (blueprint == null) {
            return Direction.NORTH;
        }
        int cx = 0;
        int cz = 0;
        for (Blueprint.Placement other : blueprint.placements()) {
            cx += other.rel().getX();
            cz += other.rel().getZ();
        }
        cx /= blueprint.size();
        cz /= blueprint.size();
        int dx = cx - p.rel().getX();
        int dz = cz - p.rel().getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static boolean takeCarriedMaterial(List<ItemStack> carried, String blockId) {
        for (int i = 0; i < carried.size(); i++) {
            ItemStack s = carried.get(i);
            if (NpcBrain.itemIdOf(s).equals(blockId)) {
                s.shrink(1);
                if (s.isEmpty()) {
                    carried.remove(i);
                }
                return true;
            }
        }
        return false;
    }

    private static boolean hasPickaxe(Mob mob) {
        return mob.getMainHandItem().getItem() instanceof PickaxeItem;
    }

    // --- DIG (basement excavation, inside the site only) ----------------------

    private void doDig(ServerLevel level, Mob mob, MemberProfile profile,
                       List<ItemStack> carried, FactionWorldData worldData) {
        if (site == null || blueprint == null || target == null || site.done()) {
            phase = site != null && site.done() ? Phase.DONE : Phase.PLAN;
            return;
        }
        if (target.distSqr(mob.blockPosition()) > REACH_SQ) {
            phase = Phase.GO;
            return;
        }
        BlockState state = level.getBlockState(target);
        if (state.isAir() || state.canBeReplaced()) {
            phase = Phase.PLACE;
            return;
        }
        if (!hasPickaxe(mob)) {
            phase = Phase.TAKE;
            return;
        }
        int skill = profile.skill(SKILL);
        int required = 2 + Math.max(0, (100 - skill) / 50);
        if (++digProgress < required) {
            mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5,
                    target.getZ() + 0.5);
            return;
        }
        digProgress = 0;
        ItemStack hand = mob.getMainHandItem();
        if (!hand.isEmpty()) {
            hand.hurtAndBreak(1, mob, EquipmentSlot.MAINHAND);
        }
        level.destroyBlock(target, false, mob);
        for (ItemStack drop : Block.getDrops(state, level, target,
                level.getBlockEntity(target), mob, hand)) {
            if (carried.size() < FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
                carried.add(drop);
            } else {
                level.addFreshEntity(new ItemEntity(level,
                        mob.getX(), mob.getY(), mob.getZ(), drop));
            }
        }
        profile.addSkill(SKILL, 1);
        phase = Phase.COLLECT;
    }

    // --- COLLECT / DELIVER ---------------------------------------------------

    private void doCollect(ServerLevel level, Mob mob, List<ItemStack> carried,
                           FactionWorldData worldData) {
        int stackLimit = FactionsWarConfig.CARRY_STACK_LIMIT.get();
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                mob.getBoundingBox().inflate(2.5), ItemEntity::isAlive);
        for (ItemEntity drop : drops) {
            if (carried.size() >= stackLimit) {
                break;
            }
            carried.add(drop.getItem().copy());
            drop.discard();
        }
        if (carried.size() >= stackLimit) {
            phase = Phase.DELIVER;
        } else {
            phase = Phase.PLAN;
        }
    }

    private void doDeliver(MinecraftServer server, ServerLevel level, Mob mob,
                           List<ItemStack> carried, FactionWorldData worldData) {
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            GatherSession.dropGoods(level, mob, carried);
            phase = Phase.IDLE;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            navigateToStorage(mob, storage);
            if (++stuckTicks >= 10) {
                stuckTicks = 0;
                GatherSession.dropGoods(level, mob, carried);
                phase = Phase.IDLE;
            }
            return;
        }
        stuckTicks = 0;
        GatherSession.deliverCarried(server, level, mob, carried, worldData);
        phase = Phase.PLAN;
    }

    // --- DONE / IDLE ---------------------------------------------------------

    private void doDone(MinecraftServer server, FactionWorldData worldData) {
        if (site != null) {
            ConstructionManager.completeSite(server, worldData, site);
        }
        site = null;
        blueprint = null;
        phase = Phase.IDLE;
    }

    private void doIdle(Mob mob) {
        mob.getNavigation().stop();
        navGoal = null;
        if (++idleTicks >= 20) {
            idleTicks = 0;
            debug(mob, "idle retry");
            phase = Phase.PLAN;
        }
    }

    private static void debug(Mob mob, String message) {
        if (dev.factions.war.config.FactionsWarConfig.DEBUG_LOGGING.get()) {
            LOG.info("[build {} @ {}] {}", mob.getUUID(), mob.blockPosition(), message);
        }
    }
}
