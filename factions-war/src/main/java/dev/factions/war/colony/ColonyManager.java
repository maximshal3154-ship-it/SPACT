package dev.factions.war.colony;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.VacancyModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Founding colonies (spec 14.1, user request): the AI picks a real world
 * spot that suits the chosen kind — farmland near soil for agricultural,
 * known ore deposits for mining, solid ground for production/universal —
 * registers the outpost and records it in the chronicle. Colony buildings
 * are raised later through the normal construction system.
 */
public final class ColonyManager {

    private static final int MAX_COLONIES = 4;

    /** Colonies need breathing room; no two outposts in the same spot. */
    private static final int MIN_COLONY_GAP = 48;

    private ColonyManager() {
    }

    /** Attempts to found a colony of the given kind; null reason on success. */
    @Nullable
    public static String found(MinecraftServer server, FactionSaveData data,
                               Faction faction, FactionWorldData worldData, ColonyType type) {
        if (!FactionsWarConfig.COLONIES_ENABLED.get()) {
            return "disabled";
        }
        if (!ColonySitePolicy.canFound(faction.members().size(),
                worldData.colonies().size(), MAX_COLONIES)) {
            return "limit";
        }
        ResourceKey<Level> dim = server.overworld().dimension();
        BlockPos capital = faction.capitalPos();
        BlockPos anchor = capital == null ? BlockPos.ZERO : capital;
        ServerLevel level = server.overworld();

        BlockPos site = findSite(level, anchor, type, worldData.knownDeposits(dim),
                worldData.colonies());
        if (site == null) {
            return "no_site";
        }
        long now = server.overworld().getGameTime();
        Colony colony = new Colony(
                "colony-" + (worldData.colonies().size() + 1) + "-" + now,
                faction.id().value(),
                type,
                dim,
                site,
                now);
        worldData.addColony(colony);
        worldData.infra().addNode(colony.id() + "@" + site.toShortString(),
                dim, site, "COLONY_" + type.name());
        data.addChronicleEvent(new ChronicleEvent(
                now,
                ChronicleEvent.TYPE_FOUNDING,
                "faction.colony_founded",
                List.of(faction.id().value()),
                type.name().toLowerCase() + " " + site.getX() + " "
                        + site.getY() + " " + site.getZ()));
        return null;
    }

    /** The AI's own choice of what colony the faction needs next. */
    @Nullable
    public static ColonyType autoFound(MinecraftServer server, FactionSaveData data,
                                       Faction faction, FactionWorldData worldData) {
        if (!ColonySitePolicy.canFound(faction.members().size(),
                worldData.colonies().size(), MAX_COLONIES)) {
            return null;
        }
        Map<String, Integer> storage = StorageManager.countItems(server, worldData);
        int food = 0;
        for (String id : VacancyModel.FOOD_ITEMS) {
            food += storage.getOrDefault(id, 0);
        }
        int minerals = storage.getOrDefault("minecraft:cobblestone", 0)
                + storage.getOrDefault("minecraft:stone", 0)
                + storage.getOrDefault("minecraft:oak_log", 0)
                + storage.getOrDefault("minecraft:raw_iron", 0)
                + storage.getOrDefault("minecraft:iron_ingot", 0);
        int shops = 0;
        for (dev.factions.war.build.ConstructionSite s : worldData.sites()) {
            if (s.type().startsWith("shop@")) {
                shops++;
            }
        }
        ColonyType type = ColonySitePolicy.pickType(food, minerals, shops,
                faction.members().size());
        return found(server, data, faction, worldData, type) == null ? type : null;
    }

    @Nullable
    private static BlockPos findSite(ServerLevel level, BlockPos anchor, ColonyType type,
                                     List<BlockPos> deposits, List<Colony> existing) {
        for (int r = 24; r <= 96; r += 8) {
            for (int dx = -r; dx <= r; dx += 4) {
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int px = anchor.getX() + dx;
                    int pz = anchor.getZ() + dz;
                    // Surface height, not the anchor Y: the capital/storage may
                    // be underground or unset (flat worlds, hillside sites).
                    int py = level.getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                            px, pz);
                    BlockPos pos = new BlockPos(px, py, pz);
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    boolean tooClose = existing.stream().anyMatch(c ->
                            c.pos() != null && c.pos().distSqr(pos) <
                                    (long) MIN_COLONY_GAP * MIN_COLONY_GAP);
                    if (tooClose) {
                        continue;
                    }
                    if (suits(level, pos, type, deposits)) {
                        return pos.immutable();
                    }
                }
            }
        }
        return null;
    }

    private static boolean suits(ServerLevel level, BlockPos pos, ColonyType type,
                                 List<BlockPos> deposits) {
        BlockPos ground = pos;
        int tries = 0;
        while (tries++ < 8 && !level.getBlockState(ground).isAir()) {
            ground = ground.above();
        }
        if (tries >= 8) {
            return false;
        }
        BlockState below = level.getBlockState(ground.below());
        FluidState fluid = level.getFluidState(ground.below());
        if (below.isAir() || !fluid.isEmpty()) {
            return false;
        }
        return switch (type) {
            case AGRICULTURAL -> below.is(Blocks.GRASS_BLOCK)
                    || below.is(Blocks.DIRT)
                    || below.is(Blocks.PODZOL);
            case MINING -> deposits.stream().anyMatch(d -> d.distSqr(pos) < 32 * 32);
            case PRODUCTION, UNIVERSAL -> true;
        };
    }
}
