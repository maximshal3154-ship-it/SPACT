package dev.factions.war.trade;

import com.mojang.logging.LogUtils;
import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.Currency;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.sim.NpcBrain;
import dev.factions.war.work.GatherSession;
import dev.factions.war.work.WorkSession;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Physical caravan work (spec 10.1): one member walks to the origin storage,
 * loads real goods, walks to the destination faction's storage, unloads them,
 * takes real currency as payment and carries it back home. If the caravan is
 * lost, the cargo drops in the world exactly where the carrier fell (spec 10.3).
 */
public class CaravanSession implements WorkSession {

    private static final Logger LOG = LogUtils.getLogger();

    private enum Phase {
        GOTO_ORIGIN, LOAD, OUT, DELIVER, BACK, UNLOAD, DONE
    }

    private Phase phase = Phase.GOTO_ORIGIN;
    @Nullable
    private Caravan caravan;
    private int repathCooldown;
    private int failedPaths;
    private int watchTicks;
    private int loadAttempts;
    private int payAttempts;
    private int deliverAttempts;
    @Nullable
    private BlockPos lastPos;
    private String debug = "IDLE";
    @Nullable
    private BlockPos targetDebug;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     dev.factions.war.member.MemberProfile profile,
                     List<ItemStack> carried, FactionWorldData worldData) {
        if (caravan == null) {
            caravan = worldData.caravanOfCarrier(mob.getUUID());
        }
        if (caravan == null || !caravan.active()) {
            finish(profile, worldData, caravan);
            debug = "DONE";
            return;
        }
        switch (phase) {
            case GOTO_ORIGIN -> doGotoOrigin(level, mob, worldData, profile);
            case LOAD -> doLoad(server, level, mob, carried, worldData, profile);
            case OUT -> doTravelOut(level, mob, carried, worldData, profile);
            case DELIVER -> doDeliver(server, level, mob, carried, worldData, profile);
            case BACK -> doTravelBack(level, mob, carried, worldData, profile);
            case UNLOAD -> doUnload(server, level, mob, carried, worldData, profile);
            case DONE -> debug = "DONE";
        }
    }

    private void doGotoOrigin(ServerLevel level, Mob mob, FactionWorldData worldData,
                              dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_GOTO_ORIGIN";
        if (approach(mob, c.fromPos())) {
            phase = Phase.LOAD;
        } else {
            checkLost(level, mob, List.of(), worldData, profile, c);
        }
    }

    private void doLoad(MinecraftServer server, ServerLevel level, Mob mob,
                        List<ItemStack> carried, FactionWorldData worldData,
                        dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_LOAD";
        int remaining = c.count() - c.loaded();
        for (int i = 0; i < 3 && remaining > 0; i++) {
            ItemStack taken = StorageManager.withdraw(server, worldData, c.dim(),
                    mob.blockPosition(), s -> NpcBrain.itemIdOf(s).equals(c.item()),
                    Math.min(64, remaining));
            if (taken == null) {
                break;
            }
            carried.add(taken);
            remaining -= taken.getCount();
            c.setLoaded(c.loaded() + taken.getCount());
            worldData.touch();
        }
        if (c.loaded() >= c.count()) {
            c.setState(Caravan.State.OUT);
            worldData.touch();
            phase = Phase.OUT;
            if (FactionsWarConfig.DEBUG_LOGGING.get()) {
                LOG.info("[caravan {}] loaded {} x{}", c.id(), c.item(), c.loaded());
            }
            return;
        }
        if (++loadAttempts > 20) {
            if (c.loaded() > 0) {
                c.setState(Caravan.State.OUT);
                worldData.touch();
                phase = Phase.OUT;
            } else {
                abort(level, mob, carried, worldData, profile, "caravan_failed");
            }
        }
    }

    private void doTravelOut(ServerLevel level, Mob mob, List<ItemStack> carried,
                             FactionWorldData worldData,
                             dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_OUT";
        if (approach(mob, c.toPos())) {
            c.setState(Caravan.State.DELIVERED);
            worldData.touch();
            phase = Phase.DELIVER;
            if (FactionsWarConfig.DEBUG_LOGGING.get()) {
                LOG.info("[caravan {}] arrived at destination", c.id());
            }
        } else {
            checkLost(level, mob, carried, worldData, profile, c);
        }
    }

    private void doDeliver(MinecraftServer server, ServerLevel level, Mob mob,
                           List<ItemStack> carried, FactionWorldData worldData,
                           dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_DELIVER";
        FactionWorldData destWorld = FactionSaveData.get(server)
                .getOrCreateWorldData(c.toFaction());
        List<ItemStack> goods = takeGoods(carried, c.item(), c.count() - c.delivered());
        if (!goods.isEmpty()) {
            int attempted = 0;
            for (ItemStack stack : goods) {
                attempted += stack.getCount();
            }
            List<ItemStack> leftovers = StorageManager.deposit(server, destWorld,
                    c.dim(), c.toPos(), goods);
            int leftoverCount = 0;
            for (ItemStack stack : leftovers) {
                leftoverCount += stack.getCount();
            }
            int deliveredNow = attempted - leftoverCount;
            c.setDelivered(c.delivered() + deliveredNow);
            carried.addAll(leftovers);
            deliverAttempts = 0;
            worldData.touch();
            if (FactionsWarConfig.DEBUG_LOGGING.get()) {
                LOG.info("[caravan {}] deliver: attempted {} leftovers {} deliveredNow {} total {}",
                        c.id(), attempted, leftoverCount, deliveredNow, c.delivered());
            }
        }
        int owed = c.delivered() * c.pricePerUnit() - c.paidMinor();
        if (owed > 0 && payAttempts < 8) {
            payAttempts++;
            List<ItemStack> payment = new ArrayList<>();
            int taken = takePayment(level, destWorld, c.toPos(), owed, payment);
            if (taken > 0) {
                c.addPaidMinor(taken);
                carried.addAll(payment);
                worldData.touch();
            }
        }
        if (FactionsWarConfig.DEBUG_LOGGING.get() && payAttempts > 0) {
            LOG.info("[caravan {}] pay: owed {} paid {} attempts {}",
                    c.id(), owed, c.paidMinor(), payAttempts);
        }
        if (c.delivered() > 0 && (c.paidMinor() >= c.delivered() * c.pricePerUnit()
                || payAttempts >= 8)) {
            FactionSaveData.get(server).addChronicleEvent(new ChronicleEvent(
                    server.overworld().getGameTime(),
                    ChronicleEvent.TYPE_CARAVAN,
                    "faction.caravan_delivered",
                    List.of(c.fromFaction(), c.toFaction()),
                    c.item() + " x" + c.delivered() + ", paid " + c.paidMinor()));
            c.setState(Caravan.State.BACK);
            worldData.touch();
            phase = Phase.BACK;
        } else if (c.delivered() == 0 && ++deliverAttempts >= 8) {
            c.setState(Caravan.State.BACK);
            worldData.touch();
            phase = Phase.BACK;
        }
    }

    private void doTravelBack(ServerLevel level, Mob mob, List<ItemStack> carried,
                              FactionWorldData worldData,
                              dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_BACK";
        if (approach(mob, c.fromPos())) {
            c.setState(Caravan.State.BACK);
            phase = Phase.UNLOAD;
        } else {
            checkLost(level, mob, carried, worldData, profile, c);
        }
    }

    private void doUnload(MinecraftServer server, ServerLevel level, Mob mob,
                          List<ItemStack> carried, FactionWorldData worldData,
                          dev.factions.war.member.MemberProfile profile) {
        Caravan c = caravan;
        debug = "CARAVAN_UNLOAD";
        if (!carried.isEmpty()) {
            List<ItemStack> leftovers = StorageManager.deposit(server, worldData,
                    c.dim(), c.fromPos(), carried);
            carried.clear();
            for (ItemStack stack : leftovers) {
                if (!stack.isEmpty()) {
                    carried.add(stack);
                }
            }
        }
        if (carried.isEmpty()) {
            FactionSaveData.get(server).addChronicleEvent(new ChronicleEvent(
                    server.overworld().getGameTime(),
                    ChronicleEvent.TYPE_CARAVAN,
                    "faction.caravan_returned",
                    List.of(c.fromFaction(), c.toFaction()),
                    c.item() + " x" + c.delivered() + ", revenue " + c.paidMinor()));
            finish(profile, worldData, c);
            debug = "DONE";
        }
    }

    /**
     * Waypoint-free long walk: repath when idle, watch for real progress and
     * abort the caravan if the route stays blocked (cargo drops physically).
     */
    private boolean approach(Mob mob, BlockPos target) {
        targetDebug = target;
        if (target.distSqr(mob.blockPosition()) <= 36.0) {
            return true;
        }
        if (mob.getNavigation().isDone()) {
            if (repathCooldown > 0) {
                repathCooldown--;
            } else {
                boolean ok = mob.getNavigation().moveTo(
                        target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.05);
                repathCooldown = ok ? 30 : 80;
                if (!ok) {
                    failedPaths++;
                }
            }
        }
        watchTicks++;
        if (watchTicks >= 80) {
            watchTicks = 0;
            if (lastPos != null && lastPos.distSqr(mob.blockPosition()) < 4.0) {
                failedPaths++;
            }
            lastPos = mob.blockPosition();
        }
        return false;
    }

    private void checkLost(ServerLevel level, Mob mob, List<ItemStack> carried,
                           FactionWorldData worldData,
                           dev.factions.war.member.MemberProfile profile, Caravan c) {
        if (failedPaths > 8) {
            abort(level, mob, carried, worldData, profile, "caravan_lost");
        }
    }

    private void abort(ServerLevel level, Mob mob, List<ItemStack> carried,
                       FactionWorldData worldData,
                       dev.factions.war.member.MemberProfile profile, String chronicleKey) {
        Caravan c = caravan;
        dev.factions.war.sim.NpcBrain brain =
                dev.factions.war.sim.BrainManager.brainOf(mob.getUUID());
        if (brain != null && brain.carried() != carried && !carried.isEmpty()) {
            GatherSession.dropCarried(level, mob, carried);
        }
        if (brain != null && !brain.carried().isEmpty()) {
            GatherSession.dropCarried(level, mob, brain.carried());
        }
        if (c != null) {
            if (level.getServer() != null) {
                FactionSaveData.get(level.getServer()).addChronicleEvent(new ChronicleEvent(
                        level.getServer().overworld().getGameTime(),
                        ChronicleEvent.TYPE_CARAVAN,
                        "faction." + chronicleKey,
                        List.of(c.fromFaction(), c.toFaction()),
                        c.item() + " x" + (c.count() - c.delivered())));
            }
            c.setState(Caravan.State.LOST);
            worldData.removeCaravan(c);
        }
        profile.setProfession(c == null ? "unassigned" : c.priorProfession());
        phase = Phase.DONE;
        debug = "DONE";
    }

    private void finish(dev.factions.war.member.MemberProfile profile,
                        FactionWorldData worldData, @Nullable Caravan c) {
        profile.setProfession(c == null ? "unassigned" : c.priorProfession());
        if (c != null) {
            worldData.removeCaravan(c);
        }
        phase = Phase.DONE;
    }

    private static List<ItemStack> takeGoods(List<ItemStack> carried, String itemId, int max) {
        List<ItemStack> out = new ArrayList<>();
        int need = max;
        Iterator<ItemStack> it = carried.iterator();
        while (it.hasNext() && need > 0) {
            ItemStack s = it.next();
            if (NpcBrain.itemIdOf(s).equals(itemId)) {
                int take = Math.min(need, s.getCount());
                out.add(s.split(take));
                need -= take;
                if (s.isEmpty()) {
                    it.remove();
                }
            }
        }
        return out;
    }

    /**
     * The item this carrier must not eat as ration food mid-route, or null
     * when no active caravan cargo is protected (spec 10: cargo reaches the
     * destination intact or drops on death, never into the carrier's stomach).
     */
    @Nullable
    public String cargoItem() {
        return caravan == null || !caravan.active() ? null : caravan.item();
    }

    /**
     * Pays exactly (no overpay): blocks for full 81s, ingots for 9s, nuggets
     * for the remainder. Only real iron currency from destination storages.
     */
    private static int takePayment(ServerLevel level, FactionWorldData destWorld,
                                   BlockPos near, int needed, List<ItemStack> payment) {
        List<BlockPos> storages = new ArrayList<>(destWorld.storagesIn(level.dimension()));
        storages.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(near)));
        int taken = 0;
        int[] denominations = {81, 9, 1};
        for (int value : denominations) {
            for (BlockPos pos : storages) {
                if (taken >= needed) {
                    break;
                }
                if (!(level.getBlockEntity(pos) instanceof Container container)) {
                    continue;
                }
                for (int i = 0; i < container.getContainerSize() && taken < needed; i++) {
                    ItemStack stack = container.getItem(i);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    Currency currency = Currency.byItemId(NpcBrain.itemIdOf(stack)).orElse(null);
                    if (currency == null || currency.scale() != Currency.MetalScale.IRON
                            || currency.baseValue() != value) {
                        continue;
                    }
                    int units = Math.min(stack.getCount(),
                            (needed - taken) / value);
                    if (units <= 0) {
                        continue;
                    }
                    payment.add(stack.split(units));
                    if (stack.isEmpty()) {
                        container.setItem(i, ItemStack.EMPTY);
                    }
                    taken += units * value;
                }
                container.setChanged();
            }
        }
        return taken;
    }

    @Override
    public String phaseDebug() {
        return debug;
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return targetDebug;
    }
}
