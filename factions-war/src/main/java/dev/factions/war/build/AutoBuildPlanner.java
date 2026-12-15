package dev.factions.war.build;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.job.VacancyModel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Autonomous council construction (spec 12, 15.2): each pass every faction
 * whose governance allows council decisions asks {@link BuildNeedPolicy} what
 * to build next and starts that project near its own storage. The king in
 * MANUAL mode keeps exclusive control (spec 23.1); MIXED and AUTONOMOUS
 * factions develop on their own. One new project per faction per pass keeps
 * the pace gentle and the project limit (spec 34) respected. Used when the
 * neural-network brain is disabled in the config.
 */
public final class AutoBuildPlanner {

    private AutoBuildPlanner() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.AUTO_BUILD_ENABLED.get()
                || !FactionsWarConfig.CONSTRUCTION_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionManager.data(server);
        for (Faction faction : data.factions().values()) {
            if (!faction.governanceMode().councilAllowed()) {
                continue;
            }
            FactionWorldData worldData = data.getOrCreateWorldData(faction.id().value());
            plan(server, data, faction, worldData);
        }
    }

    private static void plan(MinecraftServer server, FactionSaveData data,
                             Faction faction, FactionWorldData worldData) {
        ResourceKey<Level> dim = server.overworld().dimension();
        Map<String, Integer> storage = StorageManager.countItems(server, worldData);
        int food = 0;
        for (String id : VacancyModel.FOOD_ITEMS) {
            food += storage.getOrDefault(id, 0);
        }

        int houses = 0;
        int shops = 0;
        int barracks = 0;
        int forts = 0;
        boolean townhall = false;
        boolean castle = false;
        boolean wall = false;
        for (dev.factions.war.build.ConstructionSite s : worldData.sites()) {
            if (!s.dimension().equals(dim)) {
                continue;
            }
            if (s.type().equals(Blueprints.TOWNHALL)) {
                townhall = true;
            } else if (s.type().equals(Blueprints.CASTLE)) {
                castle = true;
            } else if (s.type().startsWith(StyledBlueprints.WALL + "@")) {
                wall = true;
            } else if (s.type().startsWith(StyledBlueprints.HOUSE + "@")) {
                houses++;
            } else if (s.type().startsWith(StyledBlueprints.SHOP + "@")) {
                shops++;
            } else if (s.type().startsWith(StyledBlueprints.BARRACKS + "@")) {
                barracks++;
            } else if (s.type().startsWith(StyledBlueprints.FORT + "@")) {
                forts++;
            }
        }

        Map<String, Map<String, Integer>> kindCosts = new HashMap<>();
        for (String kind : List.of(Blueprints.TOWNHALL, Blueprints.CASTLE,
                StyledBlueprints.HOUSE, StyledBlueprints.SHOP,
                StyledBlueprints.BARRACKS, StyledBlueprints.FORT,
                StyledBlueprints.WALL)) {
            String resolved = ConstructionManager.resolveStyledType(worldData, faction, kind);
            dev.factions.war.build.Blueprint blueprint = Blueprints.byName(resolved);
            if (blueprint != null) {
                kindCosts.put(kind, blueprint.costs());
            }
        }

        BuildNeedPolicy.Input input = new BuildNeedPolicy.Input(
                faction.members().size(),
                food,
                townhall,
                castle,
                houses,
                shops,
                barracks,
                forts,
                wall,
                atWar(data, faction.id().value()),
                FactionsWarConfig.AUTO_BUILD_WALL_MIN_MEMBERS.get(),
                storage,
                kindCosts);
        String want = BuildNeedPolicy.nextProject(input);
        if (want == null) {
            return;
        }
        String result = ConstructionManager.startProject(server, faction, worldData, want);
        if (ConstructionManager.STARTED.equals(result)) {
            data.addChronicleEvent(new ChronicleEvent(
                    server.overworld().getGameTime(),
                    ChronicleEvent.TYPE_BUILDING,
                    "faction.build_planned",
                    List.of(faction.id().value()),
                    want));
        }
    }

    private static boolean atWar(FactionSaveData data, String factionId) {
        for (Faction other : data.factions().values()) {
            String otherId = other.id().value();
            if (!otherId.equals(factionId)
                    && data.diplomacy().state(factionId, otherId) == DiplomacyState.WAR) {
                return true;
            }
        }
        return false;
    }
}
