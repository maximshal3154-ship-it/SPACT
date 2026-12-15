package dev.factions.war.build;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.TreasuryManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Construction planning (spec 11, 12.2): picks a real site for a blueprint
 * around the faction's storage, enforces project limits, and finalizes
 * completed buildings (chronicle event; the castle's basement chest is linked
 * as the faction treasury \u2014 a real vanilla container, spec 8.4).
 */
public final class ConstructionManager {

    private static final Logger LOG = LogUtils.getLogger();

    /** Result codes for /faction build. */
    public static final String STARTED = "started";
    public static final String DISABLED = "disabled";
    public static final String EXISTS = "exists";
    public static final String NO_STORAGE = "no_storage";
    public static final String NO_SITE = "no_site";
    public static final String REQUIRES_TOWNHALL = "requires_townhall";
    public static final String LIMIT = "limit";
    public static final String UNKNOWN = "unknown";

    private static final int MIN_SITE_GAP = 12;

    private ConstructionManager() {
    }

    public static int activeSiteCount(FactionWorldData worldData) {
        return worldData.activeSiteCount();
    }

    /**
     * Starts a project if the world actually offers a usable site. Never
     * mutates blocks here \u2014 builders do the physical work.
     */
    public static String startProject(MinecraftServer server, Faction faction,
                                      FactionWorldData worldData, String type) {
        if (!FactionsWarConfig.CONSTRUCTION_ENABLED.get()) {
            return DISABLED;
        }
        String resolved = resolveStyledType(worldData, faction, type);
        Blueprint blueprint = Blueprints.byName(resolved);
        if (blueprint == null) {
            return UNKNOWN;
        }
        if (worldData.activeSiteOfType(server.overworld().dimension(), resolved) != null) {
            return EXISTS;
        }
        if (worldData.activeSiteCount() >= FactionsWarConfig.MAX_BUILD_PROJECTS.get()) {
            return LIMIT;
        }
        if (Blueprints.CASTLE.equals(blueprint.name())
                && !worldData.hasCompletedSite(server.overworld().dimension(), Blueprints.TOWNHALL)) {
            return REQUIRES_TOWNHALL;
        }
        ResourceKey<Level> dim = server.overworld().dimension();
        ServerLevel level = server.overworld();
        BlockPos anchor = pickAnchor(faction, worldData, dim);
        if (anchor == null) {
            return NO_STORAGE;
        }
        BlockPos site = findSite(level, worldData, blueprint, anchor);
        if (site == null) {
            return NO_SITE;
        }
        worldData.addSite(new ConstructionSite(faction.id().value(), blueprint.name(),
                dim, site));
        return STARTED;
    }

    @Nullable
    private static BlockPos pickAnchor(Faction faction, FactionWorldData worldData,
                                       ResourceKey<Level> dim) {
        BlockPos center = faction.capitalPos();
        BlockPos nearest = worldData.nearestStorage(dim,
                center == null ? BlockPos.ZERO : center);
        if (nearest != null) {
            return nearest;
        }
        var all = worldData.storagesIn(dim);
        return all.isEmpty() ? null : all.iterator().next();
    }

    /**
     * Styled kinds resolve to a concrete faction architecture variant: each
     * new project of a kind rotates through the faction's 4 arch styles
     * (stage 19, spec 11.3), so a village mixes visually distinct buildings.
     */
    public static String resolveStyledType(FactionWorldData worldData, Faction faction,
                                           String type) {
        List<ArchStyle> styles = ArchStyles.of(faction.id().value());
        if (StyledBlueprints.WALL.equals(type)) {
            return StyledBlueprints.typeName(StyledBlueprints.WALL, styles.get(0), 0);
        }
        if (StyledBlueprints.isStyledKind(type)) {
            int count = 0;
            for (ConstructionSite s : worldData.sites()) {
                if (s.type().equals(type) || s.type().startsWith(type + "@")) {
                    count++;
                }
            }
            int variant = count % styles.size();
            return StyledBlueprints.typeName(type, styles.get(variant), variant);
        }
        return type;
    }

    /**
     * Spiral search (radius 8..24, step 2) around the anchor; ground must be
     * within \u00b12 of the anchor level and \u226590% of the build positions free.
     */
    @Nullable
    private static BlockPos findSite(ServerLevel level, FactionWorldData worldData,
                                     Blueprint blueprint, BlockPos anchor) {
        int[] yOffsets = {0, 1, -1, 2, -2};
        for (int r = 8; r <= 24; r += 2) {
            for (int dx = -r; dx <= r; dx += 2) {
                for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    for (int dy : yOffsets) {
                        BlockPos origin = anchor.offset(dx, dy, dz);
                        if (!level.isLoaded(origin)) {
                            continue;
                        }
                        if (tooCloseToWorldData(worldData, level.dimension(), origin)) {
                            continue;
                        }
                        if (siteFits(level, blueprint, origin)) {
                            return origin;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean tooCloseToWorldData(FactionWorldData worldData,
                                               ResourceKey<Level> dim, BlockPos origin) {
        for (ConstructionSite s : worldData.sites()) {
            if (s.dimension().equals(dim) && s.origin().distSqr(origin) < MIN_SITE_GAP * MIN_SITE_GAP) {
                return true;
            }
        }
        return false;
    }

    private static boolean siteFits(ServerLevel level, Blueprint blueprint, BlockPos origin) {
        BlockState below = level.getBlockState(origin.below());
        FluidState belowFluid = level.getFluidState(origin.below());
        if (below.isAir() || !belowFluid.isEmpty()) {
            return false;
        }
        int wallPositions = 0;
        int wallFree = 0;
        for (Blueprint.Placement p : blueprint.placements()) {
            BlockPos pos = origin.offset(p.rel());
            if (!level.isLoaded(pos)) {
                return false;
            }
            BlockState state = level.getBlockState(pos);
            boolean fluid = !level.getFluidState(pos).isEmpty();
            if (p.rel().getY() == 0) {
                if (fluid || !(state.isAir() || state.canBeReplaced())) {
                    return false;
                }
            } else if (p.rel().getY() > 0) {
                wallPositions++;
                if (!fluid && (state.isAir() || state.canBeReplaced())) {
                    wallFree++;
                }
            }
        }
        return wallPositions == 0 || wallFree * 10 >= wallPositions * 9;
    }

    /**
     * Periodic validation of all sites (called from BrainManager). The saved
     * cursor can drift from the real world when the blueprint changes between
     * sessions or block edits are lost, so every pass realigns the cursor
     * against actual blocks before completion is ever declared.
     */
    public static void tick(MinecraftServer server) {
        FactionSaveData data = FactionManager.data(server);
        for (Faction faction : data.factions().values()) {
            FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
            for (ConstructionSite site : worldData.sites()) {
                ServerLevel level = server.getLevel(site.dimension());
                if (level == null || !level.isLoaded(site.origin())) {
                    continue;
                }
                Blueprint blueprint = Blueprints.byName(site.type());
                if (blueprint == null) {
                    continue;
                }
                int rewind = firstMismatch(level, site, blueprint);
                if (rewind < 0) {
                    if (site.nextIndex() >= blueprint.size() && !site.done()) {
                        completeSite(server, worldData, site);
                    }
                    continue;
                }
                if (rewind < site.nextIndex() || site.nextIndex() >= blueprint.size()) {
                    if (site.done()) {
                        site.markActive();
                    }
                    site.rewindTo(rewind);
                    LOG.info("[construction {} @ {}] world mismatch at index {} ({}), cursor rewound",
                            site.type(), site.origin(), rewind,
                            level.getBlockState(site.origin()
                                    .offset(blueprint.placements().get(rewind).rel())).getBlock());
                }
            }
        }
    }

    /** Finishes a site: chronicle event and, for castles, treasury auto-link. */
    public static void completeSite(MinecraftServer server, FactionWorldData worldData,
                                    ConstructionSite site) {
        ServerLevel level = server.getLevel(site.dimension());
        if (level != null && !level.isLoaded(site.origin())) {
            return;
        }
        Blueprint blueprint = Blueprints.byName(site.type());
        if (level != null && blueprint != null) {
            int rewind = firstMismatch(level, site, blueprint);
            if (rewind >= 0) {
                if (site.done()) {
                    site.markActive();
                }
                site.rewindTo(rewind);
                LOG.info("[construction {} @ {}] world mismatch at index {} ({}), cursor rewound",
                        site.type(), site.origin(), rewind,
                        level.getBlockState(site.origin()
                                .offset(blueprint.placements().get(rewind).rel())).getBlock());
                return;
            }
        }
        if (site.done()) {
            return;
        }
        site.markDone();
        LOG.info("[construction {} @ {}] completed", site.type(), site.origin());
        worldData.infra().addNode(site.type() + "@" + site.origin().toShortString(),
                site.dimension(), site.origin(), site.type().toUpperCase());
        BlockPos treasureAt = blueprint != null && blueprint.treasuryChestRel() != null
                ? site.origin().offset(blueprint.treasuryChestRel()) : null;
        Faction faction = FactionManager.data(server).getFaction(site.factionId());
        if (faction != null && treasureAt != null
                && faction.treasuryPos() == null
                && site.dimension().equals(server.overworld().dimension())) {
            TreasuryManager.link(server, faction, site.dimension(), treasureAt);
        }
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_BUILDING,
                "faction.building_completed",
                List.of(site.factionId()),
                site.type() + " " + site.origin().getX() + " "
                        + site.origin().getY() + " " + site.origin().getZ()));
    }

    /**
     * The saved cursor and the world can drift apart (e.g. block edits lost by
     * a hard crash while saved data survived). Verify every placement against
     * the real world before declaring completion and rewind to the first cell
     * whose block type does not match so the builder rebuilds it.
     */
    private static int firstMismatch(ServerLevel level, ConstructionSite site,
                                     Blueprint blueprint) {
        for (int i = 0; i < blueprint.size(); i++) {
            Blueprint.Placement p = blueprint.placements().get(i);
            BlockPos pos = site.origin().offset(p.rel());
            if (!level.isLoaded(pos)) {
                return -1;
            }
            BlockState existing = level.getBlockState(pos);
            net.minecraft.world.level.block.Block expected =
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK
                            .get(net.minecraft.resources.ResourceLocation.parse(p.blockId()));
            if (existing.getBlock() != expected) {
                return i;
            }
        }
        return -1;
    }
}
