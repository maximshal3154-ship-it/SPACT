package dev.factions.war.ai;

import dev.factions.war.build.Blueprints;
import dev.factions.war.build.ConstructionManager;
import dev.factions.war.build.StyledBlueprints;
import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.colony.ColonyManager;
import dev.factions.war.diplomacy.DiplomacyOps;
import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.Currency;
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
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs one {@link FactionBrain} per faction (user request): the network
 * scores actions from the faction's real state, the best feasible action is
 * executed through the existing managers, and the outcome since the previous
 * pass is fed back as a reward so each faction's brain adapts. Player-issued
 * tasks queued via /faction task run first and override autonomous choice.
 * Weights persist inside the faction's world data.
 */
public final class FactionBrainManager {

    private static final Map<String, NeuralNet> NETS = new ConcurrentHashMap<>();
    private static final Map<String, FactionBrain.Snapshot> LAST = new ConcurrentHashMap<>();
    private static final Map<String, Integer> LAST_ACTION = new ConcurrentHashMap<>();
    private static final Map<String, float[]> LAST_SCORES = new ConcurrentHashMap<>();

    private FactionBrainManager() {
    }

    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.BRAIN_ENABLED.get()) {
            return;
        }
        FactionSaveData data = FactionManager.data(server);
        for (Faction faction : data.factions().values()) {
            if (!faction.governanceMode().councilAllowed()) {
                continue;
            }
            try {
                pass(server, data, faction);
            } catch (Exception e) {
                dev.factions.war.FactionsWar.LOGGER.error("faction brain pass failed for {}",
                        faction.id(), e);
            }
        }
    }

    @javax.annotation.Nullable
    public static float[] lastScores(String factionId) {
        return LAST_SCORES.get(factionId);
    }

    @javax.annotation.Nullable
    public static String lastActionName(String factionId) {
        Integer a = LAST_ACTION.get(factionId);
        return a == null ? null : FactionBrain.ACTION_NAMES.get(a);
    }

    private static void pass(MinecraftServer server, FactionSaveData data, Faction faction) {
        String id = faction.id().value();
        FactionWorldData worldData = data.getOrCreateWorldData(id);
        NeuralNet net = NETS.computeIfAbsent(id, k -> loadOrSeed(worldData, id));

        Map<String, Integer> storage = StorageManager.countItems(server, worldData);
        FactionBrain.Snapshot snapshot = snapshot(server, data, faction, worldData, storage);

        Integer prevAction = LAST_ACTION.get(id);
        FactionBrain.Snapshot prev = LAST.get(id);
        if (prevAction != null && prev != null) {
            // Aggregated NPC experience feeds the civilization brain (stage 20.2.2)
            java.util.List<Float> rates = new java.util.ArrayList<>();
            for (java.util.UUID member : faction.members()) {
                dev.factions.war.member.MemberProfile p = data.getProfile(member);
                if (p != null) {
                    rates.add(p.memory().overallSuccessRate());
                }
            }
            float workforce = FactionBrain.workforceTerm(FactionBrain.aggregateWorkforce(rates));
            FactionBrain.learn(net, reward(prev, snapshot) + workforce, prevAction);
        }

        boolean taskExecuted = false;
        String task = worldData.pollBrainTask();
        if (task != null) {
            taskExecuted = executeTask(server, data, faction, worldData, task);
            if (!taskExecuted) {
                data.addChronicleEvent(new ChronicleEvent(
                        server.overworld().getGameTime(),
                        ChronicleEvent.TYPE_MEMBERSHIP,
                        "faction.task_failed",
                        List.of(id),
                        task));
            }
        }

        int action = FactionBrain.A_IDLE;
        if (!taskExecuted) {
            if (seatOfPower(server, faction, worldData, snapshot)) {
                action = FactionBrain.A_IDLE;
            } else {
                Map<String, Map<String, Integer>> kindCosts = kindCosts(worldData, faction);
                float[] scores = FactionBrain.scores(net, snapshot);
                LAST_SCORES.put(id, scores);
                java.util.Set<String> activeKinds = new java.util.HashSet<>();
                for (dev.factions.war.build.ConstructionSite site : worldData.sites()) {
                    String t = site.type();
                    activeKinds.add(t.contains("@")
                            ? t.substring(0, t.indexOf('@')) : t);
                }
                for (int candidate : FactionBrain.rankedActions(scores, snapshot,
                        kindCosts, storage, activeKinds, worldData.sites().size())) {
                    if (execute(server, data, faction, worldData, candidate)) {
                        action = candidate;
                        break;
                    }
                }
            }
        }

        LAST.put(id, snapshot);
        LAST_ACTION.put(id, action);
        worldData.setBrainTag(net.save());
    }

    private static NeuralNet loadOrSeed(FactionWorldData worldData, String factionId) {
        NeuralNet loaded = NeuralNet.load(worldData.brainTag());
        if (loaded != null && loaded.inputSize() == FactionBrain.INPUTS
                && loaded.hiddenSize() == FactionBrain.HIDDEN
                && loaded.outputSize() == FactionBrain.OUTPUTS) {
            return loaded;
        }
        long seed = factionId.hashCode() * 31L + 17;
        return new NeuralNet(FactionBrain.INPUTS, FactionBrain.HIDDEN,
                FactionBrain.OUTPUTS, new Random(seed));
    }

    private static FactionBrain.Snapshot snapshot(MinecraftServer server, FactionSaveData data,
                                                  Faction faction, FactionWorldData worldData,
                                                  Map<String, Integer> storage) {
        ResourceKey<Level> dim = server.overworld().dimension();
        int food = 0;
        for (String foodId : VacancyModel.FOOD_ITEMS) {
            food += storage.getOrDefault(foodId, 0);
        }
        long treasury = 0;
        for (Currency c : Currency.values()) {
            treasury += storage.getOrDefault(c.itemId(), 0) * c.baseValue();
        }
        int houses = 0;
        int shops = 0;
        int barracks = 0;
        int forts = 0;
        boolean wall = false;
        boolean townhall = false;
        boolean castle = false;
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
        int warCount = 0;
        for (Faction other : data.factions().values()) {
            String otherId = other.id().value();
            if (!otherId.equals(faction.id().value())
                    && data.diplomacy().state(faction.id().value(), otherId) == DiplomacyState.WAR) {
                warCount++;
            }
        }
        return new FactionBrain.Snapshot(
                faction.members().size(),
                food,
                houses,
                shops,
                barracks,
                forts,
                wall,
                townhall,
                castle,
                warCount > 0,
                warCount,
                worldData.militia().size(),
                worldData.activeSiteCount(),
                treasury);
    }

    /** Progress signal between two passes: housing, food, wealth, population. */
    private static float reward(FactionBrain.Snapshot prev, FactionBrain.Snapshot now) {
        float prevMembers = Math.max(1, prev.memberCount());
        float nowMembers = Math.max(1, now.memberCount());
        float foodDelta = (now.foodStock() / (2f * nowMembers))
                - (prev.foodStock() / (2f * prevMembers));
        float housingDelta = ((float) now.houses() / now.housingDemand())
                - ((float) prev.houses() / prev.housingDemand());
        float wealthDelta = (float) (Math.log1p(now.treasuryValue())
                - Math.log1p(prev.treasuryValue())) / 4f;
        float popDelta = (now.memberCount() - prev.memberCount()) * 0.25f;
        float reward = foodDelta * 0.5f + housingDelta * 0.3f
                + wealthDelta * 0.3f + popDelta;
        return Math.max(-1f, Math.min(1f, reward));
    }

    /**
     * The seat of power is a hard prerequisite (village needs a town hall, a
     * city needs a castle, spec 11.3): the brain starts it directly, like a
     * fixed first build order, before the network takes over. Returns true
     * when a seat project was just started.
     */
    private static boolean seatOfPower(MinecraftServer server, Faction faction,
                                       FactionWorldData worldData, FactionBrain.Snapshot s) {
        if (!s.hasTownhall()) {
            return startBuild(server, faction, worldData, Blueprints.TOWNHALL);
        }
        if (s.hasTownhall() && !s.hasCastle()) {
            return startBuild(server, faction, worldData, Blueprints.CASTLE);
        }
        return false;
    }

    private static boolean execute(MinecraftServer server, FactionSaveData data,
                                   Faction faction, FactionWorldData worldData, int action) {
        String kind = FactionBrain.buildKind(action);
        if (kind != null) {
            return startBuild(server, faction, worldData, kind);
        }
        return switch (action) {
            case FactionBrain.A_MOBILIZE ->
                    dev.factions.war.military.MobilizationManager.mobilizeOnce(server, faction) > 0;
            case FactionBrain.A_SEEK_PEACE -> seekPeace(server, data, faction);
            default -> {
                ColonyManager.autoFound(server, data, faction, worldData);
                yield false;
            }
        };
    }

    private static boolean startBuild(MinecraftServer server, Faction faction,
                                      FactionWorldData worldData, String kind) {
        String result = ConstructionManager.startProject(server, faction, worldData, kind);
        if (ConstructionManager.STARTED.equals(result)) {
            FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                    server.overworld().getGameTime(),
                    ChronicleEvent.TYPE_BUILDING,
                    "faction.build_planned",
                    List.of(faction.id().value()),
                    kind));
            return true;
        }
        return false;
    }

    private static boolean seekPeace(MinecraftServer server, FactionSaveData data,
                                     Faction faction) {
        String id = faction.id().value();
        for (Faction other : data.factions().values()) {
            String otherId = other.id().value();
            if (!otherId.equals(id) && data.diplomacy().state(id, otherId) == DiplomacyState.WAR) {
                DiplomacyOps.adjust(data, id, otherId,
                        FactionsWarConfig.PEACE_OFFER_RELATION.get(),
                        server.overworld().getGameTime());
                return true;
            }
        }
        return false;
    }

    /**
     * Player tasks: "build:<type>", "mobilize", "demobilize", "peace:<id>",
     * "war:<id>". Returns true when the task was accepted for execution this
     * pass (it is then removed from the queue by the caller).
     */
    private static boolean executeTask(MinecraftServer server, FactionSaveData data,
                                       Faction faction, FactionWorldData worldData, String task) {
        String[] parts = task.split(":", 2);
        String head = parts[0];
        String arg = parts.length > 1 ? parts[1] : "";
        String id = faction.id().value();
        switch (head) {
            case "build" -> {
                return startBuild(server, faction, worldData, arg);
            }
            case "mobilize" -> {
                return dev.factions.war.military.MobilizationManager.mobilizeOnce(server, faction) > 0;
            }
            case "demobilize" -> {
                return dev.factions.war.military.MobilizationManager.demobilize(server, faction) > 0;
            }
            case "peace" -> {
                if (!arg.isBlank() && !arg.equals(id)
                        && data.diplomacy().state(id, arg) == DiplomacyState.WAR) {
                    DiplomacyOps.set(data, id, arg, 0, server.overworld().getGameTime());
                    return true;
                }
                return false;
            }
            case "war" -> {
                if (!arg.isBlank() && !arg.equals(id)) {
                    DiplomacyOps.set(data, id, arg, -100, server.overworld().getGameTime());
                    return true;
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private static Map<String, Map<String, Integer>> kindCosts(FactionWorldData worldData,
                                                               Faction faction) {
        Map<String, Map<String, Integer>> costs = new HashMap<>();
        for (String kind : List.of(Blueprints.TOWNHALL, Blueprints.CASTLE,
                StyledBlueprints.HOUSE, StyledBlueprints.SHOP,
                StyledBlueprints.BARRACKS, StyledBlueprints.FORT,
                StyledBlueprints.WALL)) {
            String resolved = ConstructionManager.resolveStyledType(worldData, faction, kind);
            dev.factions.war.build.Blueprint blueprint = Blueprints.byName(resolved);
            if (blueprint != null) {
                costs.put(kind, blueprint.costs());
            }
        }
        return costs;
    }
}
