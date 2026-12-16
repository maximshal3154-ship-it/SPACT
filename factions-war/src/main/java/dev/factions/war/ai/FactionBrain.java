package dev.factions.war.ai;

import dev.factions.war.build.BuildNeedPolicy;
import dev.factions.war.build.StyledBlueprints;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The faction's "AI player" (user request; spec 15, 31.1): a small neural
 * network turns a normalized snapshot of the faction's real state into
 * scores for a fixed action set — what to build, whether to mobilize, seek
 * peace, or idle. Pure logic over plain numbers so it is unit-tested without
 * a world; {@code dev.factions.war.ai.FactionBrainManager} feeds it real
 * saved data and executes the chosen action through the existing managers.
 */
public final class FactionBrain {

    public static final int A_BUILD_HOUSE = 0;
    public static final int A_BUILD_SHOP = 1;
    public static final int A_BUILD_BARRACKS = 2;
    public static final int A_BUILD_FORT = 3;
    public static final int A_BUILD_WALL = 4;
    public static final int A_MOBILIZE = 5;
    public static final int A_SEEK_PEACE = 6;
    public static final int A_IDLE = 7;

    public static final List<String> ACTION_NAMES = List.of(
            "build_house", "build_shop", "build_barracks", "build_fort",
            "build_wall", "mobilize", "seek_peace", "idle");

    public static final int INPUTS = 12;
    public static final int HIDDEN = 8;
    public static final int OUTPUTS = ACTION_NAMES.size();

    private FactionBrain() {
    }

    /**
     * Real faction state, gathered by the manager from saved data and actual
     * storage contents.
     */
    public record Snapshot(
            int memberCount,
            int foodStock,
            int houses,
            int shops,
            int barracks,
            int forts,
            boolean hasWall,
            boolean hasTownhall,
            boolean hasCastle,
            boolean atWar,
            int warCount,
            int militiaSize,
            int activeSites,
            long treasuryValue) {

        public int housingDemand() {
            return memberCount / 2 + 1;
        }
    }

    /** Normalized features fed to the network, all clamped to 0..1. */
    public static float[] features(Snapshot s) {
        int members = Math.max(1, s.memberCount());
        return new float[]{
                clamp(s.foodStock() / (2f * members)),
                clamp((float) s.houses() / s.housingDemand()),
                clamp(s.shops() / 2f),
                clamp((s.barracks() + s.forts()) / 2f),
                s.hasWall() ? 1f : 0f,
                s.hasTownhall() ? 1f : 0f,
                s.hasCastle() ? 1f : 0f,
                s.atWar() ? 1f : 0f,
                clamp((float) s.militiaSize() / members),
                clamp(s.warCount() / 3f),
                clamp(s.activeSites() / 4f),
                clamp((float) (Math.log1p(s.treasuryValue())
                        / Math.log1p(64 * 9 + 64)))
        };
    }

    /** Forward pass; returns one score per action in {@link #ACTION_NAMES}. */
    public static float[] scores(NeuralNet net, Snapshot s) {
        return net.forward(features(s));
    }

    /** Index of the highest-scored action. */
    public static int decide(float[] scores) {
        if (scores == null || scores.length == 0) {
            return A_IDLE;
        }
        int best = 0;
        for (int k = 1; k < scores.length; k++) {
            if (scores[k] > scores[best]) {
                best = k;
            }
        }
        return best;
    }

    /**
     * Actions ranked best-first. Build actions whose materials are absent,
     * whose kind already has an active construction site, or that would push
     * the faction past its concurrent-site cap (builders are limited, spec
     * 11.2) are pushed to the end instead of being dropped, so the faction
     * still tries them when nothing better exists.
     */
    public static List<Integer> rankedActions(float[] scores, Snapshot s,
                                              Map<String, Map<String, Integer>> kindCosts,
                                              Map<String, Integer> storage,
                                              java.util.Set<String> activeKinds,
                                              int activeSites) {
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < scores.length; k++) {
            order.add(k);
        }
        order.sort((a, b) -> Float.compare(scores[b], scores[a]));
        List<Integer> out = new ArrayList<>(order.size());
        List<Integer> deferred = new ArrayList<>();
        for (int action : order) {
            String kind = buildKind(action);
            int siteCap = Math.max(2, s.memberCount() / 2);
            if (kind == null || kindCosts.get(kind) == null) {
                out.add(action);
            } else if (activeKinds.contains(kind) || activeSites >= siteCap
                    || !BuildNeedPolicy.materialsAvailable(storage, kindCosts.get(kind))) {
                deferred.add(action);
            } else {
                out.add(action);
            }
        }
        out.addAll(deferred);
        return out;
    }

    @javax.annotation.Nullable
    public static String buildKind(int action) {
        return switch (action) {
            case A_BUILD_HOUSE -> StyledBlueprints.HOUSE;
            case A_BUILD_SHOP -> StyledBlueprints.SHOP;
            case A_BUILD_BARRACKS -> StyledBlueprints.BARRACKS;
            case A_BUILD_FORT -> StyledBlueprints.FORT;
            case A_BUILD_WALL -> StyledBlueprints.WALL;
            default -> null;
        };
    }

    /**
     * REINFORCE-style online learning: the outcome since the last decision
     * ({@code reward}, roughly -1..1) nudges the previously chosen action's
     * target up or down, and one SGD step is taken. Repeated good choices
     * become more likely, harmful ones less.
     */
    public static void learn(NeuralNet net, float reward, int chosenAction) {
        if (net.outputSize() != OUTPUTS || chosenAction < 0
                || chosenAction >= net.outputSize()) {
            return;
        }
        float[] target = new float[OUTPUTS];
        float step = clamp(reward) * 0.5f;
        target[chosenAction] = step;
        net.train(target, 0.05f);
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /**
     * Aggregated workforce experience term (stage 20.2.2): the civilization
     * reward includes how successful its workers have become. Pure average of
     * per-NPC overall success rates; individual profiles are never modified
     * by this — the state only reads their experience.
     */
    public static float aggregateWorkforce(java.util.List<Float> memberSuccessRates) {
        if (memberSuccessRates == null || memberSuccessRates.isEmpty()) {
            return 0.5f;
        }
        float sum = 0f;
        for (Float r : memberSuccessRates) {
            sum += r == null ? 0.5f : r;
        }
        return Math.max(0f, Math.min(1f, sum / memberSuccessRates.size()));
    }

    /** Reward contribution of a skilled workforce: positive above 50% success. */
    public static float workforceTerm(float avgSuccessRate) {
        return (avgSuccessRate - 0.5f) * 0.2f;
    }
}
