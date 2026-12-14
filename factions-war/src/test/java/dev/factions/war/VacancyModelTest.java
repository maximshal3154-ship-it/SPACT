package dev.factions.war;

import dev.factions.war.job.JobType;
import dev.factions.war.job.VacancyModel;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VacancyModelTest {

    private static Map<String, Integer> counts(Object... pairs) {
        Map<String, Integer> map = new java.util.HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    @Test
    void hungryFactionWantsFarmers() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:dirt", 500), 4, Map.of());
        assertTrue(want.getOrDefault(JobType.FARMER, 0) >= 1);
    }

    @Test
    void wellFedFactionNeedsNoFarmers() {
        Map<String, Integer> c = counts("minecraft:bread", 64, "minecraft:potato", 64);
        Map<JobType, Integer> want = VacancyModel.computeVacancies(c, 4, Map.of());
        assertEquals(0, want.getOrDefault(JobType.FARMER, 0));
    }

    @Test
    void metalShortageWantsMiner() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 100), 3, Map.of());
        assertEquals(1, want.getOrDefault(JobType.MINER, 0));
    }

    @Test
    void metalSurplusNeedsNoMiner() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 100, "minecraft:raw_iron", 40), 3, Map.of());
        assertEquals(0, want.getOrDefault(JobType.MINER, 0));
    }

    @Test
    void woodShortageWantsLumberjack() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 100, "minecraft:raw_iron", 40), 3, Map.of());
        assertEquals(1, want.getOrDefault(JobType.LUMBERJACK, 0));
    }

    @Test
    void currentJobsAreSubtracted() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:dirt", 100), 5, Map.of(JobType.FARMER, 2, JobType.MINER, 1));
        assertEquals(0, want.getOrDefault(JobType.FARMER, 0));
        assertEquals(0, want.getOrDefault(JobType.MINER, 0));
    }

    @Test
    void assignmentsNeverExceedPopulation() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:dirt", 100), 2, Map.of());
        int total = want.values().stream().mapToInt(Integer::intValue).sum();
        assertTrue(total <= 2);
    }

    @Test
    void zeroPopulationNoVacancies() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:dirt", 100), 0, Map.of());
        assertEquals(0, want.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void rawMetalStockWantsSmith() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64, "minecraft:raw_iron", 5), 3, Map.of());
        org.junit.jupiter.api.Assertions.assertEquals(1, want.getOrDefault(JobType.SMITH, 0));
    }

    @Test
    void noRawMetalNeedsNoSmith() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64, "minecraft:iron_ingot", 5), 3, Map.of());
        org.junit.jupiter.api.Assertions.assertEquals(0, want.getOrDefault(JobType.SMITH, 0));
    }

    @Test
    void activeSiteCreatesBuilderVacancy() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64, "minecraft:oak_planks", 200), 4, Map.of(), 1);
        assertEquals(1, want.getOrDefault(JobType.BUILDER, 0));
    }

    @Test
    void builderVacancyCappedAtTwoPerSite() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64, "minecraft:oak_planks", 200), 6, Map.of(), 5);
        assertEquals(2, want.getOrDefault(JobType.BUILDER, 0));
    }

    @Test
    void noSitesNoBuilders() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64, "minecraft:oak_planks", 200), 4, Map.of(), 0);
        assertEquals(0, want.getOrDefault(JobType.BUILDER, 0));
    }

    @Test
    void legacyThreeArgOverloadStillWorks() {
        Map<JobType, Integer> want = VacancyModel.computeVacancies(
                counts("minecraft:bread", 64), 3, Map.of());
        assertEquals(1, want.getOrDefault(JobType.MINER, 0));
        assertEquals(0, want.getOrDefault(JobType.BUILDER, 0));
    }
}
