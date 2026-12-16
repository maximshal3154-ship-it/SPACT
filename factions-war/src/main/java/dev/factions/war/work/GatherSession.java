package dev.factions.war.work;

import dev.factions.war.ai.NpcMemory;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.WorldProtection;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.economy.StorageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

/**
 * Physical gather work (spec 7): the NPC walks to real blocks, breaks them with
 * a real tool, picks up the real drops and carries them to a linked storage
 * container. Drops are never conjured: everything the NPC carries was picked
 * up from the world, and anything still carried is dropped back if the NPC is
 * removed. Deposits are positions of ore blocks actually found by scanning.
 *
 * One instance is a small state machine ticking with the NPC brain (every
 * aiTickInterval ticks); navigation runs continuously between ticks.
 */
public class GatherSession implements WorkSession {

    public enum ToolKind { NONE, PICKAXE, AXE }

    public enum Phase { SCAN, GET_TOOL, GO, WORK, COLLECT, DELIVER, IDLE }

    private final ToolKind tool;
    private final boolean useDeposits;
    private final boolean replant;
    private final Predicate<BlockState> targetPredicate;
    private final String skillId;

    private Phase phase = Phase.SCAN;
    @Nullable
    private BlockPos anchor;
    @Nullable
    private BlockPos target;
    private int scanX, scanY, scanZ;
    private boolean scanComplete;
    private int scanDepth = 16;
    private int progress;
    private int stuckTicks;
    private int idleTicks;
    /** Ticks spent in the current work episode; drives the learning reward. */
    private int episodeTicks;
    /** Goods gathered in the current episode; reward basis, recorded once. */
    private int episodeGoods;
    /** True while an episode is open; prevents double reward for one task. */
    private boolean episodeOpen;

    public GatherSession(ToolKind tool, boolean useDeposits, boolean replant,
                         Predicate<BlockState> targetPredicate, String skillId) {
        this.tool = tool;
        this.useDeposits = useDeposits;
        this.replant = replant;
        this.targetPredicate = targetPredicate;
        this.skillId = skillId;
    }

    public Phase phase() {
        return phase;
    }

    @Nullable
    public BlockPos target() {
        return target;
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

    public static GatherSession miner() {
        return new GatherSession(ToolKind.PICKAXE, true, false, GatherSession::isOre,
                MemberProfile.SKILL_MINING);
    }

    public static GatherSession lumberjack() {
        return new GatherSession(ToolKind.AXE, false, false,
                s -> s.is(BlockTags.LOGS), MemberProfile.SKILL_WOODCUTTING);
    }

    public static GatherSession farmer() {
        return new GatherSession(ToolKind.NONE, false, true,
                s -> s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s),
                MemberProfile.SKILL_FARMING);
    }

    public static boolean isOre(BlockState state) {
        return state.is(BlockTags.COAL_ORES) || state.is(BlockTags.IRON_ORES)
                || state.is(BlockTags.COPPER_ORES) || state.is(BlockTags.GOLD_ORES)
                || state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.REDSTONE_ORES)
                || state.is(BlockTags.LAPIS_ORES) || state.is(BlockTags.EMERALD_ORES);
    }

    /**
     * @param carried the NPC's real drop buffer; mutated by this session
     */
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (episodeOpen) {
            episodeTicks++;
        }
        switch (phase) {
            case SCAN -> doScan(level, mob, profile, carried, worldData);
            case GET_TOOL -> doGetTool(server, level, mob, worldData);
            case GO -> doGo(mob, profile);
            case WORK -> doWork(level, mob, profile, carried, worldData);
            case COLLECT -> doCollect(level, mob, carried);
            case DELIVER -> doDeliver(server, level, mob, profile, carried, worldData);
            case IDLE -> doIdle(mob);
        }
    }

    // --- SCAN ---------------------------------------------------------------

    private void doScan(ServerLevel level, Mob mob, MemberProfile profile, List<ItemStack> carried,
                        FactionWorldData worldData) {
        if (target != null) {
            BlockState state = level.getBlockState(target);
            if (targetPredicate.test(state)) {
                phase = Phase.GO;
                return;
            }
            target = null;
        }

        if (useDeposits) {
            BlockPos deposit = pickDeposit(level, mob, worldData, profile);
            if (deposit != null) {
                target = deposit;
                phase = Phase.GO;
                return;
            }
            if (!carried.isEmpty()) {
                phase = Phase.DELIVER;
                return;
            }
        }

        if (anchor == null || scanComplete) {
            anchor = mob.blockPosition();
            scanX = -FactionsWarConfig.GATHER_RADIUS.get();
            scanY = 0;
            scanZ = -FactionsWarConfig.GATHER_RADIUS.get();
            scanComplete = false;
        }

        int budget = FactionsWarConfig.SCAN_BLOCK_BUDGET.get();
        int radius = FactionsWarConfig.GATHER_RADIUS.get();
        int top = replant ? 4 : 8;
        while (budget-- > 0) {
            BlockPos pos = anchor.offset(scanX, scanY, scanZ);
            BlockState state = level.getBlockState(pos);
            if (targetPredicate.test(state)) {
                boolean axeProtected = tool == ToolKind.AXE
                        && WorldProtection.protectedAt(level, pos);
                if (axeProtected) {
                    target = null;
                } else if (useDeposits) {
                    worldData.addDeposit(level.dimension(), pos);
                } else {
                    target = pos.immutable();
                    phase = Phase.GO;
                    return;
                }
            }
            scanX++;
            if (scanX > radius) {
                scanX = -radius;
                scanZ++;
                if (scanZ > radius) {
                    scanZ = -radius;
                    if (scanY >= 0) {
                        scanY = scanY >= top ? -1 : scanY + 1;
                    } else {
                        scanY = scanY - 1;
                    }
                    if (scanY < -scanDepth) {
                        scanComplete = true;
                        break;
                    }
                }
            }
        }
        if (scanComplete && !carried.isEmpty()) {
            phase = Phase.DELIVER;
        }
    }

    @Nullable
    private BlockPos pickDeposit(ServerLevel level, Mob mob, FactionWorldData worldData,
                                 MemberProfile profile) {
        String dim = level.dimension().location().toString();
        BlockPos best = null;
        float bestRank = 0f; // anything below 0 (dangerous) is never chosen
        for (BlockPos pos : worldData.depositsIn(level.dimension())) {
            BlockState state = level.isLoaded(pos) ? level.getBlockState(pos) : null;
            if (state == null || !targetPredicate.test(state)) {
                worldData.removeDeposit(level.dimension(), pos);
                continue;
            }
            double d = pos.distSqr(mob.blockPosition());
            if (d > 64.0 * 64.0) {
                continue;
            }
            boolean dangerous = profile.memory().isDangerous(dim, pos.getX(), pos.getY(), pos.getZ());
            float learned = profile.memory().depositScore(dim, pos.getX(), pos.getY(), pos.getZ());
            float rank = NpcMemory.rank(learned, d, dangerous);
            if (best == null || rank > bestRank) {
                bestRank = rank;
                best = pos;
            }
        }
        return best;
    }

    // --- GET_TOOL -----------------------------------------------------------

    private void doGetTool(MinecraftServer server, ServerLevel level, Mob mob, FactionWorldData worldData) {
        if (hasTool(mob)) {
            phase = Phase.SCAN;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            phase = Phase.IDLE;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(), storage.getZ() + 0.5, 1.1);
            return;
        }
        Predicate<ItemStack> filter = s -> switch (tool) {
            case PICKAXE -> s.getItem() instanceof PickaxeItem;
            case AXE -> s.getItem() instanceof AxeItem;
            default -> false;
        };
        ItemStack taken = StorageManager.withdraw(server, worldData, level.dimension(),
                mob.blockPosition(), filter, 1);
        if (taken != null) {
            mob.setItemInHand(InteractionHand.MAIN_HAND, taken);
            phase = Phase.SCAN;
        } else {
            phase = Phase.IDLE;
        }
    }

    private boolean hasTool(Mob mob) {
        if (tool == ToolKind.NONE) {
            return true;
        }
        ItemStack hand = mob.getMainHandItem();
        return switch (tool) {
            case PICKAXE -> hand.getItem() instanceof PickaxeItem;
            case AXE -> hand.getItem() instanceof AxeItem;
            default -> true;
        };
    }

    // --- GO / WORK ----------------------------------------------------------

    private void doGo(Mob mob, MemberProfile profile) {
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
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 1.1);
        if (!moving || mob.getNavigation().isDone()) {
            if (++stuckTicks >= 3) {
                stuckTicks = 0;
                abandonTarget(profile, mob.level(), "stuck");
            }
        } else {
            stuckTicks = 0;
        }
    }

    private void doWork(ServerLevel level, Mob mob, MemberProfile profile,
                        List<ItemStack> carried, FactionWorldData worldData) {
        if (target == null || !targetPredicate.test(level.getBlockState(target))) {
            abandonTarget(profile, level, "target_gone");
            return;
        }
        if (tool == ToolKind.AXE && WorldProtection.protectedAt(level, target)) {
            abandonTarget(profile, level, "protected");
            return;
        }
        if (!hasTool(mob)) {
            phase = Phase.GET_TOOL;
            return;
        }
        double dist = target.distSqr(mob.blockPosition());
        if (dist > 42.25) {
            phase = Phase.GO;
            return;
        }
        if (dist > 6.25) {
            boolean moving = mob.getNavigation().moveTo(target.getX() + 0.5,
                    target.getY() + 0.5, target.getZ() + 0.5, 1.1);
            if (!moving || mob.getNavigation().isDone()) {
                if (++stuckTicks >= 6) {
                    stuckTicks = 0;
                    abandonTarget(profile, level, "stuck");
                }
            } else {
                stuckTicks = 0;
            }
            return;
        }
        mob.getNavigation().stop();
        int skill = profile.skill(skillId);
        int required = 2 + Math.max(0, (100 - skill) / 50);
        if (++progress < required) {
            mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
            return;
        }
        progress = 0;

        BlockState state = level.getBlockState(target);
        Block block = state.getBlock();
        ItemStack hand = mob.getMainHandItem();
        if (!hand.isEmpty()) {
            hand.hurtAndBreak(1, mob, EquipmentSlot.MAINHAND);
        }
        level.destroyBlock(target, true, mob);
        if (useDeposits) {
            worldData.removeDeposit(level.dimension(), target);
        }
        profile.addSkill(skillId, 1);
        // Learning (stage 20.2): a real successful break reinforces this spot.
        if (!episodeOpen) {
            episodeOpen = true;
            episodeTicks = 0;
            episodeGoods = 0;
        }
        episodeGoods++;
        profile.memory().recordDepositOutcome(dimKey(level), target.getX(), target.getY(),
                target.getZ(), 1.0f);
        phase = Phase.COLLECT;
        idleTicks = 0;
        if (replant && block instanceof CropBlock crop) {
            Item seed = seedFor(crop);
            if (seed != null && takeCarried(carried, seed, 1) != null) {
                level.setBlock(target, crop.defaultBlockState(), 3);
            }
        }
    }

    @Nullable
    private static Item seedFor(CropBlock crop) {
        if (crop == Blocks.WHEAT) {
            return Items.WHEAT_SEEDS;
        }
        if (crop == Blocks.CARROTS) {
            return Items.CARROT;
        }
        if (crop == Blocks.POTATOES) {
            return Items.POTATO;
        }
        if (crop == Blocks.BEETROOTS) {
            return Items.BEETROOT_SEEDS;
        }
        return null;
    }

    // --- COLLECT / DELIVER --------------------------------------------------

    private void doCollect(ServerLevel level, Mob mob, List<ItemStack> carried) {
        if (carried.size() >= FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
            phase = Phase.DELIVER;
            return;
        }
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                mob.getBoundingBox().inflate(2.5), ItemEntity::isAlive);
        for (ItemEntity drop : drops) {
            if (carried.size() >= FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
                break;
            }
            ItemStack stack = drop.getItem();
            carried.add(stack.copy());
            drop.discard();
        }
        if (drops.isEmpty() && carried.size() < FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
            ItemEntity far = level.getEntitiesOfClass(ItemEntity.class,
                    mob.getBoundingBox().inflate(8.0), ItemEntity::isAlive).stream()
                    .filter(d -> target == null || d.blockPosition().distSqr(target) < 64.0)
                    .findFirst().orElse(null);
            if (far != null) {
                mob.getNavigation().moveTo(far.getX(), far.getY(), far.getZ(), 1.1);
                idleTicks = 0;
                return;
            }
        }
        if (drops.isEmpty() && ++idleTicks >= 2) {
            idleTicks = 0;
            target = null;
            phase = Phase.SCAN;
        }
    }

    private void doDeliver(MinecraftServer server, ServerLevel level, Mob mob,
                           MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (carried.isEmpty()) {
            finishEpisode(profile, true);
            phase = Phase.SCAN;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            GatherSession.dropCarried(level, mob, carried);
            finishEpisode(profile, false);
            phase = Phase.IDLE;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(), storage.getZ() + 0.5, 1.1);
            if (++stuckTicks >= 6) {
                stuckTicks = 0;
                GatherSession.dropGoods(level, mob, carried);
                finishEpisode(profile, false);
                phase = Phase.IDLE;
            }
            return;
        }
        stuckTicks = 0;
        deliverCarried(server, level, mob, carried, worldData);
        finishEpisode(profile, true);
        profile.memory().recordEvent(NpcMemory.Event.KIND_SUCCESS,
                dimKey(level), storage.getX(), storage.getY(), storage.getZ(), level.getGameTime());
        phase = Phase.SCAN;
    }

    /**
     * Closes the current work episode exactly once and records its internal
     * reward (stage 20.2): goods delivered relative to time spent. Reward is a
     * learning signal only — no game currency or items involved.
     */
    private void finishEpisode(MemberProfile profile, boolean success) {
        if (!episodeOpen) {
            return; // nothing to reward; prevents double counting
        }
        episodeOpen = false;
        float reward = success
                ? Math.min(3f, episodeGoods / (1f + episodeTicks / 200f))
                : -0.5f;
        profile.memory().recordEpisode(skillId, success, reward);
        episodeTicks = 0;
        episodeGoods = 0;
    }

    /**
     * Deposits carried goods into the nearest faction storage. Faction currency
     * stays in the worker's pocket (wages circulate, spec 8.5).
     */
    public static void deliverCarried(MinecraftServer server, ServerLevel level, Mob mob,
                                      List<ItemStack> carried, FactionWorldData worldData) {
        if (carried.isEmpty()) {
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null || !(level.getBlockEntity(storage) instanceof Container)) {
            return;
        }
        List<ItemStack> goods = new java.util.ArrayList<>();
        List<ItemStack> pocket = new java.util.ArrayList<>();
        for (ItemStack s : carried) {
            if (isCurrency(s)) {
                pocket.add(s);
            } else {
                goods.add(s);
            }
        }
        List<ItemStack> leftovers = StorageManager.deposit(server, worldData,
                level.dimension(), mob.blockPosition(), goods);
        carried.clear();
        carried.addAll(pocket);
        carried.addAll(leftovers);
    }

    private void doIdle(Mob mob) {
        if (++idleTicks >= 10) {
            idleTicks = 0;
            phase = Phase.SCAN;
        }
    }

    // --- helpers ------------------------------------------------------------

    private void abandonTarget() {
        target = null;
        phase = Phase.SCAN;
    }

    /**
     * Abandon with learning (stage 20.2). "stuck" penalizes the spot (the NPC
     * could have avoided it); "target_gone" is a mild neutral outcome;
     * "protected" is an external constraint — no penalty, per the reward rules
     * (never punish what the NPC cannot prevent).
     */
    private void abandonTarget(@Nullable MemberProfile profile, net.minecraft.world.level.Level level,
                               String reason) {
        if (profile != null && target != null) {
            String dim = level.dimension().location().toString();
            NpcMemory mem = profile.memory();
            switch (reason) {
                case "stuck" -> {
                    mem.recordDepositOutcome(dim, target.getX(), target.getY(), target.getZ(), -1.0f);
                    mem.recordEvent(NpcMemory.Event.KIND_STUCK, dim,
                            target.getX(), target.getY(), target.getZ(), level.getGameTime());
                }
                case "target_gone" ->
                        mem.recordDepositOutcome(dim, target.getX(), target.getY(), target.getZ(), -0.1f);
                default -> { }
            }
        }
        target = null;
        phase = Phase.SCAN;
    }

    private static String dimKey(ServerLevel level) {
        return level.dimension().location().toString();
    }

    @Nullable
    public static ItemStack takeCarried(List<ItemStack> carried, Item item, int count) {
        return takeCarried(carried, s -> s.is(item), count);
    }

    @Nullable
    public static ItemStack takeCarried(List<ItemStack> carried, Predicate<ItemStack> filter, int count) {
        for (int i = 0; i < carried.size(); i++) {
            ItemStack stack = carried.get(i);
            if (filter.test(stack)) {
                ItemStack out = stack.split(count);
                if (stack.isEmpty()) {
                    carried.remove(i);
                }
                return out;
            }
        }
        return null;
    }

    public static boolean hasItem(List<ItemStack> carried, Predicate<ItemStack> filter) {
        for (ItemStack stack : carried) {
            if (filter.test(stack)) {
                return true;
            }
        }
        return false;
    }

    public static void dropCarried(ServerLevel level, Mob mob, List<ItemStack> carried) {
        for (ItemStack stack : carried) {
            if (!stack.isEmpty()) {
                level.addFreshEntity(new ItemEntity(level,
                        mob.getX(), mob.getY() + 0.5, mob.getZ(), stack));
            }
        }
        carried.clear();
    }

    /** True when the stack is faction currency (wage/market item, spec 8.1). */
    public static boolean isCurrency(ItemStack stack) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(stack.getItem()).toString();
        return id.equals(FactionsWarConfig.WAGE_ITEM.get())
                || id.equals(FactionsWarConfig.FOOD_PRICE_ITEM.get());
    }

    /** Drops only gathered goods; currency stays in the worker's pocket. */
    public static void dropGoods(ServerLevel level, Mob mob, List<ItemStack> carried) {
        java.util.Iterator<ItemStack> it = carried.iterator();
        while (it.hasNext()) {
            ItemStack stack = it.next();
            if (!stack.isEmpty() && !isCurrency(stack)) {
                level.addFreshEntity(new ItemEntity(level,
                        mob.getX(), mob.getY() + 0.5, mob.getZ(), stack));
                it.remove();
            }
        }
    }
}
