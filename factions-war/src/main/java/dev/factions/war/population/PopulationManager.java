package dev.factions.war.population;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionDefinition;
import dev.factions.war.faction.FactionDefinitionRegistry;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.VacancyModel;
import dev.factions.war.member.FactionMembership;
import dev.factions.war.member.MembershipAttachments;
import dev.factions.war.sim.BrainManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Natural population growth (spec 16): periodically, a faction with at least a
 * breeding pair, free room under the cap and a loaded linked storage spawns one
 * more member of a vanilla species drawn from its preset {@code mobWeights}.
 * The food cost is physically withdrawn from real storages — no conjuring
 * (spec 8.5). Growth never happens without a loaded storage: it is anchored to
 * the physical settlement, matching the no-remote-magic rule (spec 32).
 */
public final class PopulationManager {

    private PopulationManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.POPULATION_GROWTH_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        for (Faction faction : data.factions().values()) {
            tickFaction(server, data, faction);
        }
    }

    private static void tickFaction(MinecraftServer server, FactionSaveData data, Faction faction) {
        int npcMembers = 0;
        for (UUID member : faction.members()) {
            if (server.getPlayerList().getPlayer(member) == null) {
                npcMembers++;
            }
        }
        if (npcMembers < 2) {
            return;
        }

        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
        Map.Entry<ResourceKey<Level>, BlockPos> anchor = findLoadedStorage(server, worldData);
        if (anchor == null) {
            return;
        }
        ServerLevel level = server.getLevel(anchor.getKey());
        if (level == null) {
            return;
        }

        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        int food = 0;
        for (String id : VacancyModel.FOOD_ITEMS) {
            food += counts.getOrDefault(id, 0);
        }

        int freeHousing;
        if (FactionsWarConfig.POPULATION_GROWTH_REQUIRES_HOUSING.get()) {
            freeHousing = HousingManager.findFreeBed(server, worldData, level, anchor.getValue()) == null ? 0 : 1;
        } else {
            freeHousing = Integer.MAX_VALUE / 2;
        }

        dev.factions.war.family.Family family = null;
        if (FactionsWarConfig.FAMILIES_ENABLED.get()) {
            family = worldData.familyWithRoom();
            if (family == null) {
                return;
            }
        }

        int births = PopulationPolicy.births(
                npcMembers,
                food,
                FactionsWarConfig.POPULATION_GROWTH_FOOD_COST.get(),
                FactionsWarConfig.POPULATION_CAP.get(),
                FactionsWarConfig.POPULATION_GROWTH_MAX_BIRTHS.get(),
                freeHousing,
                true);
        if (births <= 0) {
            return;
        }

        FactionDefinition def = FactionDefinitionRegistry.get(faction.id().value());
        for (int i = 0; i < births; i++) {
            BlockPos bed = FactionsWarConfig.POPULATION_GROWTH_REQUIRES_HOUSING.get()
                    ? HousingManager.findFreeBed(server, worldData, level, anchor.getValue()) : null;
            if (FactionsWarConfig.POPULATION_GROWTH_REQUIRES_HOUSING.get() && bed == null) {
                return;
            }
            String species = PopulationPolicy.pickWeighted(
                    def == null ? Map.of() : def.mobWeights(), level.random.nextDouble());
            if (species == null) {
                return;
            }
            spawnChild(server, data, faction, worldData, anchor.getKey(), level, anchor.getValue(),
                    bed, family, species);
        }
    }

    /** First storage container of the faction that sits in a loaded chunk. */
    @Nullable
    public static Map.Entry<ResourceKey<Level>, BlockPos> findLoadedStorage(
            MinecraftServer server, FactionWorldData worldData) {
        for (Map.Entry<ResourceKey<Level>, Set<BlockPos>> e : worldData.allStorages().entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) {
                continue;
            }
            for (BlockPos pos : e.getValue()) {
                if (level.isLoaded(pos)) {
                    return Map.entry(e.getKey(), pos.immutable());
                }
            }
        }
        return null;
    }

    private static void spawnChild(MinecraftServer server, FactionSaveData data, Faction faction,
                                   FactionWorldData worldData, ResourceKey<Level> dim,
                                   ServerLevel level, BlockPos anchor, @Nullable BlockPos bed,
                                   @Nullable dev.factions.war.family.Family family, String species) {
        int foodCost = FactionsWarConfig.POPULATION_GROWTH_FOOD_COST.get();
        ResourceLocation mobId = ResourceLocation.parse(species);
        if (!BuiltInRegistries.ENTITY_TYPE.keySet().contains(mobId)) {
            return;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(mobId);
        BlockPos pos = findSpawnPos(level, anchor);
        if (pos == null) {
            return;
        }

        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            return;
        }
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                level.random.nextFloat() * 360.0F, 0.0F);
        if (!mob.checkSpawnRules(level, MobSpawnType.MOB_SUMMONED) || !level.noCollision(mob)) {
            mob.discard();
            return;
        }
        if (!consumeFood(server, worldData, dim, anchor, foodCost)) {
            mob.discard();
            return;
        }
        level.addFreshEntity(mob);
        if (bed != null) {
            HousingManager.claim(worldData, dim, bed, mob.getUUID());
        }
        if (family != null) {
            family.addChild(mob.getUUID());
            worldData.adoptChild(family.id(), mob.getUUID());
        }
        MembershipAttachments.set(mob, new FactionMembership(faction.id().value()));
        FactionManager.joinFaction(server, faction, mob.getUUID(), null);
        BrainManager.ensureRegistered(mob);
        data.addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_POPULATION,
                "faction.population_growth",
                List.of(faction.id().value(), species),
                pos.getX() + " " + pos.getY() + " " + pos.getZ()));
        if (FactionsWarConfig.DEBUG_LOGGING.get()) {
            dev.factions.war.FactionsWar.LOGGER.info(
                    "Population growth: {} gained a {} (members now {})",
                    faction.id().value(), species, faction.members().size());
        }
    }

    private static boolean consumeFood(MinecraftServer server, FactionWorldData worldData,
                                       ResourceKey<Level> dim, BlockPos anchor, int foodCost) {
        Predicate<ItemStack> foodFilter = s -> VacancyModel.FOOD_ITEMS.contains(
                BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
        for (int i = 0; i < foodCost; i++) {
            ItemStack taken = StorageManager.withdraw(server, worldData,
                    dim, anchor, foodFilter, 1);
            if (taken == null || taken.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Solid ground with two air blocks above it, within ±3 blocks vertically of the anchor. */
    @Nullable
    private static BlockPos findSpawnPos(ServerLevel level, BlockPos anchor) {
        for (int attempt = 0; attempt < 8; attempt++) {
            int dx = level.random.nextInt(7) - 3;
            int dz = level.random.nextInt(7) - 3;
            BlockPos base = anchor.offset(dx, 0, dz);
            for (int dy = 3; dy >= -3; dy--) {
                BlockPos ground = base.offset(0, dy, 0);
                if (!level.getBlockState(ground).blocksMotion()) {
                    continue;
                }
                BlockPos feet = ground.above();
                if (level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()) {
                    return feet;
                }
            }
        }
        return null;
    }
}
