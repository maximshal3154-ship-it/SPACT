package dev.factions.war;

import dev.factions.war.sim.NpcNames;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcNamesTest {

    @Test
    void sameUuidAlwaysGetsSameName() {
        UUID id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        assertEquals(NpcNames.forUuid(id), NpcNames.forUuid(id));
    }

    @Test
    void namesHaveTwoParts() {
        UUID id = UUID.randomUUID();
        String name = NpcNames.forUuid(id);
        assertTrue(name.contains(" "));
        assertFalse(name.isBlank());
    }

    @Test
    void differentUuidsGetDifferentNamesOften() {
        long unique = java.util.stream.IntStream.range(0, 50)
                .mapToObj(i -> NpcNames.forUuid(UUID.randomUUID()))
                .distinct()
                .count();
        assertTrue(unique > 10, "expected name variety, got " + unique);
    }
}
