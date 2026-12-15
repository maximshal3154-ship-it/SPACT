package dev.factions.war;

import dev.factions.war.ai.FactionBrain;
import dev.factions.war.ai.NeuralNet;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeuralNetTest {

    @Test
    void forwardProducesOutputOfConfiguredSize() {
        NeuralNet net = new NeuralNet(FactionBrain.INPUTS, FactionBrain.HIDDEN,
                FactionBrain.OUTPUTS, new Random(1));
        float[] out = net.forward(new float[FactionBrain.INPUTS]);
        assertEquals(FactionBrain.OUTPUTS, out.length);
        for (float v : out) {
            assertTrue(Float.isFinite(v));
        }
    }

    @Test
    void learningReinforcesChosenAction() {
        NeuralNet net = new NeuralNet(FactionBrain.INPUTS, FactionBrain.HIDDEN,
                FactionBrain.OUTPUTS, new Random(7));
        float[] in = new float[FactionBrain.INPUTS];
        in[0] = 0.5f; in[5] = 0.9f;
        float[] before = net.forward(in);
        int chosen = FactionBrain.decide(before);
        float positiveBefore = before[chosen];

        FactionBrain.learn(net, 1.0f, chosen);
        float[] after = net.forward(in);
        assertTrue(after[chosen] > positiveBefore,
                "positive reward must raise the chosen action's score");
    }

    @Test
    void negativeRewardDiscouragesChosenAction() {
        NeuralNet net = new NeuralNet(FactionBrain.INPUTS, FactionBrain.HIDDEN,
                FactionBrain.OUTPUTS, new Random(7));
        float[] in = new float[FactionBrain.INPUTS];
        in[0] = 0.5f; in[5] = 0.9f;
        float[] before = net.forward(in);
        int chosen = FactionBrain.decide(before);
        float negativeBefore = before[chosen];

        FactionBrain.learn(net, -1.0f, chosen);
        float[] after = net.forward(in);
        assertTrue(after[chosen] < negativeBefore,
                "negative reward must lower the chosen action's score");
    }

    @Test
    void weightsSurviveSaveLoadRoundtrip() {
        NeuralNet net = new NeuralNet(6, 5, 4, new Random(42));
        net.forward(new float[6]);
        net.train(new float[]{0.1f, -0.2f, 0.3f, 0f}, 0.05f);
        CompoundTag tag = net.save();

        NeuralNet copy = NeuralNet.load(tag);
        assertNotNull(copy);
        float[] a = net.forward(new float[6]);
        float[] b = copy.forward(new float[6]);
        assertNotEquals(0, b.length);
        for (int i = 0; i < a.length; i++) {
            assertEquals(a[i], b[i], 1e-6f, "loaded net must reproduce scores");
        }
    }

    @Test
    void loadRejectsGarbageOrNull() {
        assertEquals(null, NeuralNet.load(null));
        assertEquals(null, NeuralNet.load(new CompoundTag()));
        CompoundTag bad = new CompoundTag();
        bad.putInt("in", 3);
        assertEquals(null, NeuralNet.load(bad));
    }

    @Test
    void rankedActionsDeferUnaffordableBuilds() {
        FactionBrain.Snapshot s = new FactionBrain.Snapshot(
                6, 20, 0, 0, 0, 0, false, true, true, false, 0, 0, 0, 4);
        Map<String, Map<String, Integer>> kindCosts = Map.of(
                "house", Map.of("minecraft:oak_planks", 100),
                "shop", Map.of("minecraft:chest", 4));
        Map<String, Integer> storage = Map.of("minecraft:chest", 8);
        float[] scores = new float[FactionBrain.OUTPUTS];
        scores[FactionBrain.A_BUILD_HOUSE] = 2.0f;
        scores[FactionBrain.A_BUILD_SHOP] = 1.0f;
        scores[FactionBrain.A_IDLE] = 0.5f;

        List<Integer> ranked = FactionBrain.rankedActions(scores, s, kindCosts, storage,
                java.util.Set.of(), 0);
        assertEquals(FactionBrain.A_BUILD_SHOP, ranked.get(0),
                "affordable shop outranks an unaffordable house");
        assertEquals(FactionBrain.A_BUILD_HOUSE, ranked.get(ranked.size() - 1),
                "unaffordable house is deferred, not dropped");
    }

    @Test
    void rankedActionsDeferKindsAlreadyUnderConstruction() {
        FactionBrain.Snapshot s = new FactionBrain.Snapshot(
                6, 20, 0, 0, 0, 0, false, true, true, false, 0, 0, 0, 4);
        Map<String, Map<String, Integer>> kindCosts = Map.of(
                "house", Map.of("minecraft:oak_planks", 10),
                "shop", Map.of("minecraft:chest", 4));
        Map<String, Integer> storage = Map.of(
                "minecraft:chest", 8, "minecraft:oak_planks", 64);
        float[] scores = new float[FactionBrain.OUTPUTS];
        scores[FactionBrain.A_BUILD_SHOP] = 2.0f;
        scores[FactionBrain.A_BUILD_HOUSE] = 1.0f;
        scores[FactionBrain.A_IDLE] = 0.5f;

        List<Integer> ranked = FactionBrain.rankedActions(scores, s, kindCosts, storage,
                java.util.Set.of("shop"), 0);
        assertEquals(FactionBrain.A_BUILD_HOUSE, ranked.get(0),
                "a kind already being built is deferred so others go first");
        assertEquals(FactionBrain.A_BUILD_SHOP, ranked.get(ranked.size() - 1),
                "active-kind build is last, not dropped");
    }

    @Test
    void rankedActionsDeferBuildsWhenTooManyActiveSites() {
        FactionBrain.Snapshot s = new FactionBrain.Snapshot(
                4, 20, 0, 0, 0, 0, false, true, true, false, 0, 0, 0, 4);
        Map<String, Map<String, Integer>> kindCosts = Map.of(
                "shop", Map.of("minecraft:chest", 4));
        Map<String, Integer> storage = Map.of("minecraft:chest", 8);
        float[] scores = new float[FactionBrain.OUTPUTS];
        scores[FactionBrain.A_BUILD_SHOP] = 2.0f;
        scores[FactionBrain.A_IDLE] = 0.5f;

        List<Integer> ranked = FactionBrain.rankedActions(scores, s, kindCosts, storage,
                java.util.Set.of(), 2);
        assertEquals(FactionBrain.A_IDLE, ranked.get(0),
                "with the site cap reached, non-build actions go first");
        assertEquals(FactionBrain.A_BUILD_SHOP, ranked.get(ranked.size() - 1),
                "capped build is deferred, not dropped");
    }

    @Test
    void featuresReflectUrgentStates() {
        FactionBrain.Snapshot starving = new FactionBrain.Snapshot(
                4, 0, 2, 1, 0, 0, true, true, true, false, 0, 0, 0, 100);
        FactionBrain.Snapshot rich = new FactionBrain.Snapshot(
                4, 40, 3, 2, 1, 1, true, true, true, false, 0, 4, 0, 9999);
        float[] a = FactionBrain.features(starving);
        float[] b = FactionBrain.features(rich);
        assertEquals(FactionBrain.INPUTS, a.length);
        assertTrue(a[0] < b[0], "food feature lower when starving");
        assertTrue(a[1] < b[1], "housing feature lower when housing is short");
        assertEquals(0f, a[0], "no food clamps to zero");
        assertTrue(b[11] > a[11], "wealth feature grows with treasury");
    }
}
