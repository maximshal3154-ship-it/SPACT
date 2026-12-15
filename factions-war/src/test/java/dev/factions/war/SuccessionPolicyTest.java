package dev.factions.war;

import dev.factions.war.social.SuccessionPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuccessionPolicyTest {

    @Test
    void familyChildInheritsBeforeLoyalMembers() {
        UUID leader = UUID.randomUUID();
        UUID child = UUID.randomUUID();
        UUID outsider = UUID.randomUUID();
        UUID loyalist = UUID.randomUUID();

        assertEquals(child, SuccessionPolicy.heir(leader, List.of(child, outsider),
                Map.of(loyalist, 95, child, 50)));
        assertEquals(loyalist, SuccessionPolicy.heir(leader, List.of(),
                Map.of(loyalist, 95, outsider, 80)));
    }

    @Test
    void nonMemberChildrenAreSkipped() {
        UUID leader = UUID.randomUUID();
        UUID outsider = UUID.randomUUID();
        UUID loyalist = UUID.randomUUID();

        assertEquals(loyalist, SuccessionPolicy.heir(leader, List.of(outsider),
                Map.of(loyalist, 40)));
    }

    @Test
    void noCandidatesMeansLeaderlessState() {
        UUID leader = UUID.randomUUID();
        assertNull(SuccessionPolicy.heir(leader, List.of(leader), Map.of()));
    }

    @Test
    void heirMustBeAMember() {
        UUID member = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        assertTrue(SuccessionPolicy.validCandidate(member, Set.of(member)));
        assertFalse(SuccessionPolicy.validCandidate(stranger, Set.of(member)));
    }
}
