package dev.factions.war.remote;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.VacancyModel;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Remote simulation (stage 17, spec 32, 7.3): while a settlement is unloaded,
 * its daily life advances abstractly — meals are consumed and known ore
 * deposits are mined by the faction's real miners — and the results are queued
 * in a per-faction ledger. On the next pass with loaded chunks the ledger is
 * reconciled against the real world: pending food is withdrawn from real
 * storages, ore is delivered only when the real ore block still exists (it is
 * removed before the drop is inserted), and pickaxe wear is settled against
 * real tools. Nothing is created from nothing and nothing is duplicated.
 */
public final class RemoteSimManager {

    private static final Predicate<ItemStack> FOOD_FILTER = s -> VacancyModel.FOOD_ITEMS.contains(
            BuiltInRegistries.ITEM.getKey(s.getItem()).toString());

    private RemoteSimManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.REMOTE_SIM_ENABLED.get()) {
            return;
        }
        FactionSaveData data = dev.factions.war.faction.FactionManager.data(server);
        long now = server.overworld().getGameTime();
        for (Faction faction : List.copyOf(data.factions().values())) {
            tickFaction(server, data, faction, now);
        }
    }

    private static void tickFaction(MinecraftServer server, FactionSaveData data,
                                    Faction faction, long now) {
        FactionWorldData worldData = data.getWorldData(faction.id().value());
        if (worldData == null || worldData.allStorages().isEmpty()) {
            return;
        }
        RemoteLedger ledger = worldData.remoteLedger();
        reconcile(server, data, faction, worldData, ledger, now);

        if (loadedStorage(server, worldData) != null) {
            return;
        }
        advance(server, data, faction, worldData, ledger, now);
    }

    /** First linked storage sitting in a loaded chunk. */
    @Nullable
    private static StorageAnchor loadedStorage(MinecraftServer server, FactionWorldData worldData) {
        for (Map.Entry<ResourceKey<Level>, java.util.Set<BlockPos>> e
                : worldData.allStorages().entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) {
                continue;
            }
            for (BlockPos pos : e.getValue()) {
                if (level.isLoaded(pos)
                        && level.getBlockEntity(pos) instanceof net.minecraft.world.Container) {
                    return new StorageAnchor(e.getKey(), pos);
                }
            }
        }
        return null;
    }

    private record StorageAnchor(ResourceKey<Level> dim, BlockPos pos) {
    }

    /**
     * Abstract daily life while unloaded (spec 32.2): one meal cycle per game
     * day per member, and miners claim known ore deposits up to the real tool
     * budget. Claims are only queues — delivery happens on reconciliation.
     */
    private static void advance(MinecraftServer server, FactionSaveData data, Faction faction,
                                FactionWorldData worldData, RemoteLedger ledger, long now) {
        ServerLevel overworld = server.overworld();
        long day = now / 24000;
        int members = faction.members().size();
        if (members > 0 && ledger.lastFoodDay() < day) {
            ledger.setLastFoodDay(day);
            ledger.addPendingFoodUnits(
                    members * FactionsWarConfig.REMOTE_FOOD_PER_MEMBER_PER_DAY.get());
            data.setDirty();
        }

        int miners = 0;
        for (java.util.UUID member : faction.members()) {
            MemberProfile profile = data.getProfile(member);
            if (profile != null && "miner".equals(profile.profession())) {
                miners++;
            }
        }
        ResourceKey<Level> dim = overworld.dimension();
        List<BlockPos> deposits = worldData.depositsIn(dim);
        int blocks = RemoteMinePolicy.blocksThisPass(
                miners,
                FactionsWarConfig.REMOTE_MINE_PER_PASS.get(),
                deposits.size(),
                ledger.toolBudgetBlocks(FactionsWarConfig.REMOTE_TOOL_USES.get()));
        for (int i = 0; i < blocks && i < deposits.size(); i++) {
            BlockPos pos = deposits.get(i);
            worldData.removeDeposit(dim, pos);
            ledger.queueOre(dim.location().toString(), pos.asLong(), now);
            ledger.addToolWear(1);
        }
        if (blocks > 0) {
            data.setDirty();
        }
    }

    /**
     * Executes queued work against the real world (spec 32.2, 33.1): pending
     * meals are withdrawn from real loaded storages; queued ore positions are
     * verified — the real ore block is destroyed and its vanilla drop inserted
     * into real storages; pickaxe wear consumes real pickaxes. A stale entry
     * (block gone, storage missing) is dropped without producing anything.
     */
    private static void reconcile(MinecraftServer server, FactionSaveData data, Faction faction,
                                  FactionWorldData worldData, RemoteLedger ledger, long now) {
        StorageAnchor anchor = loadedStorage(server, worldData);
        if (anchor == null) {
            return;
        }

        int food = 0;
        while (ledger.pendingFoodUnits() > 0) {
            ItemStack taken = StorageManager.withdraw(server, worldData,
                    anchor.dim(), anchor.pos(), FOOD_FILTER, 1);
            if (taken == null || taken.isEmpty()) {
                break;
            }
            ledger.addPendingFoodUnits(-1);
            food++;
        }

        int tools = 0;
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        int realPickaxes = counts.entrySet().stream()
                .filter(e -> e.getKey().endsWith("_pickaxe"))
                .mapToInt(Map.Entry::getValue)
                .sum();
        ledger.setPickaxes(realPickaxes);
        int usedUp = RemoteMinePolicy.toolsUsedUp(
                ledger.toolWear(), FactionsWarConfig.REMOTE_TOOL_USES.get(), realPickaxes);
        Predicate<ItemStack> pickaxeFilter = s -> BuiltInRegistries.ITEM
                .getKey(s.getItem()).toString().endsWith("_pickaxe");
        for (int i = 0; i < usedUp; i++) {
            ItemStack taken = StorageManager.withdraw(server, worldData,
                    anchor.dim(), anchor.pos(), pickaxeFilter, 1);
            if (taken == null || taken.isEmpty()) {
                break;
            }
            ledger.addToolWear(-FactionsWarConfig.REMOTE_TOOL_USES.get());
            tools++;
        }

        int ore = 0;
        for (RemoteLedger.OreEntry entry : List.copyOf(ledger.pendingOre())) {
            ServerLevel level = level(server, entry.dimension());
            if (level == null || !level.isLoaded(BlockPos.of(entry.pos()))) {
                continue;
            }
            ledger.removeOre(entry);
            BlockPos pos = BlockPos.of(entry.pos());
            BlockState state = level.getBlockState(pos);
            OreDrops.Drop drop = OreDrops.dropFor(
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            if (drop == null) {
                continue;
            }
            level.destroyBlock(pos, false);
            ItemStack stack = new ItemStack(
                    BuiltInRegistries.ITEM.get(ResourceLocation.parse(drop.itemId())), drop.count());
            StorageManager.deposit(server, worldData, level.dimension(), pos, List.of(stack));
            ore += drop.count();
        }

        if (food > 0 || ore > 0 || tools > 0) {
            data.addChronicleEvent(new ChronicleEvent(
                    now,
                    ChronicleEvent.TYPE_REMOTE,
                    "faction.remote_work",
                    List.of(faction.id().value()),
                    "food " + food + ", ore " + ore + ", tools " + tools));
            data.setDirty();
        }
    }

    @Nullable
    private static ServerLevel level(MinecraftServer server, String dimension) {
        try {
            return server.getLevel(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.parse(dimension)));
        } catch (Exception ex) {
            return null;
        }
    }
}
