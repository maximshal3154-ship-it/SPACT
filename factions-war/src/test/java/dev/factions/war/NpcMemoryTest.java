package dev.factions.war;

import dev.factions.war.ai.NpcMemory;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 20.2: individual NPC memory and experience learning.
 */
class NpcMemoryTest {

    private static final String DIM = "minecraft:overworld";

    @Test
    void depositLearningPrefersRichSpotsOverCloserOnes() {
        NpcMemory m = new NpcMemory();
        // far spot repeatedly successful, near spot repeatedly stuck
        for (int i = 0; i < 5; i++) {
            m.recordDepositOutcome(DIM, 100, 0, 100, 1.0f);
            m.recordDepositOutcome(DIM, 10, 0, 10, -0.7f);
        }
        float far = NpcMemory.rank(m.depositScore(DIM, 100, 0, 100), 40.0 * 40.0, false);
        float near = NpcMemory.rank(m.depositScore(DIM, 10, 0, 10), 10.0 * 10.0, false);
        assertTrue(far > near,
                "a learned-rich deposit must outrank a closer learned-bad one");
        // unlearned third spot ranks by pure distance
        float fresh = NpcMemory.rank(m.depositScore(DIM, 0, 0, 0), 5.0 * 5.0, false);
        assertTrue(fresh > near, "unlearned spot must beat a learned-bad one");
    }

    @Test
    void dangerousSpotsAreNeverChosenAndDriveMemoryEvents() {
        NpcMemory m = new NpcMemory();
        for (int i = 0; i < 4; i++) {
            m.recordDepositOutcome(DIM, 5, 0, 5, -1.0f);
        }
        assertTrue(m.isDangerous(DIM, 6, 0, 6), "nearby position counts as dangerous");
        assertFalse(m.isDangerous(DIM, 50, 0, 50), "far position is safe");
        assertTrue(NpcMemory.rank(1f, 1.0, true) == Float.NEGATIVE_INFINITY,
                "dangerous spots rank below everything");
        boolean hasDangerEvent = m.events().stream()
                .anyMatch(e -> NpcMemory.Event.KIND_DANGER.equals(e.kind()));
        assertTrue(hasDangerEvent, "repeated failures must create a danger memory");
    }

    @Test
    void episodesRecordedOnceWithSuccessStats() {
        NpcMemory m = new NpcMemory();
        m.recordEpisode("mining", true, 2f);
        m.recordEpisode("mining", true, 1f);
        m.recordEpisode("mining", false, -0.5f);
        NpcMemory.JobLearning l = m.job("mining");
        assertNotNull(l);
        assertEquals(3, l.episodes());
        assertEquals(2, l.successes());
        assertEquals(2f / 3f, l.successRate(), 1e-6);
        assertEquals((2f + 1f - 0.5f) / 3f, l.avgReward(), 1e-6);
        assertEquals(2f / 3f, m.overallSuccessRate(), 1e-6);
        // empty memory never claims experience
        assertEquals(0f, new NpcMemory().overallSuccessRate(), 1e-6);
    }

    @Test
    void boundedMemoryKeepsNewestEvents() {
        NpcMemory m = new NpcMemory();
        for (int i = 0; i < 100; i++) {
            m.recordEvent(NpcMemory.Event.KIND_STUCK, DIM, i, 0, 0, i);
        }
        assertEquals(NpcMemory.MAX_EVENTS, m.events().size());
        assertEquals(99, m.events().get(m.events().size() - 1).at(),
                "oldest entries evicted, newest kept");
    }

    @Test
    void depositScoresBounded() {
        NpcMemory m = new NpcMemory();
        for (int i = 0; i < 200; i++) {
            m.recordDepositOutcome(DIM, i, 0, 0, 1f);
        }
        assertTrue(m.depositScores().size() <= NpcMemory.MAX_DEPOSIT_SCORES);
    }

    @Test
    void nbtRoundtripPreservesLearning() {
        NpcMemory m = new NpcMemory();
        m.recordDepositOutcome(DIM, 12, -3, 44, 0.8f);
        m.recordEvent(NpcMemory.Event.KIND_SUCCESS, DIM, 1, 2, 3, 777);
        m.recordEpisode("farming", true, 1.5f);
        CompoundTag tag = m.save(null);
        NpcMemory copy = NpcMemory.load(tag, null);
        assertEquals(m.depositScore(DIM, 12, -3, 44),
                copy.depositScore(DIM, 12, -3, 44), 1e-6);
        assertEquals(m.events().size(), copy.events().size());
        assertNotNull(copy.job("farming"));
        assertEquals(1, copy.job("farming").episodes());
    }

    @Test
    void civilizationAggregatesWorkforceWithoutTouchingIndividuals() {
        assertEquals(0.5f, dev.factions.war.ai.FactionBrain.aggregateWorkforce(List.of()), 1e-6);
        assertEquals(0.75f, dev.factions.war.ai.FactionBrain
                .aggregateWorkforce(List.of(0.5f, 1.0f)), 1e-6);
        assertEquals(0f, dev.factions.war.ai.FactionBrain.workforceTerm(0.5f), 1e-6);
        assertTrue(dev.factions.war.ai.FactionBrain.workforceTerm(0.9f) > 0);
        assertTrue(dev.factions.war.ai.FactionBrain.workforceTerm(0.1f) < 0);
    }
}
