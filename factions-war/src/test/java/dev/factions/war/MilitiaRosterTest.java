package dev.factions.war;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.military.MilitiaMember;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MilitiaRosterTest {

    @Test
    void addFindRemoveWithDedup() {
        FactionWorldData d = new FactionWorldData();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        d.addMilitia(new MilitiaMember(a, "miner", "soldier"));
        d.addMilitia(new MilitiaMember(b, "farmer", "archer"));
        assertEquals(2, d.militia().size());
        assertNotNull(d.militiaOf(a));
        assertEquals("soldier", d.militiaOf(a).klass());
        d.addMilitia(new MilitiaMember(a, "lumberjack", "soldier"));
        assertEquals(2, d.militia().size());
        assertEquals("lumberjack", d.militiaOf(a).priorProfession());
        assertNull(d.militiaOf(UUID.randomUUID()));
        d.removeMilitia(d.militiaOf(a));
        assertEquals(1, d.militia().size());
        assertNull(d.militiaOf(a));
    }

    @Test
    void nbtRoundtrip() {
        FactionWorldData d = new FactionWorldData();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        d.addMilitia(new MilitiaMember(a, "miner", "soldier"));
        d.addMilitia(new MilitiaMember(b, "unassigned", "archer"));

        FactionWorldData restored = FactionWorldData.load(d.save(null), null);
        assertEquals(2, restored.militia().size());
        MilitiaMember ra = restored.militiaOf(a);
        assertNotNull(ra);
        assertEquals("miner", ra.priorProfession());
        assertEquals("soldier", ra.klass());
        MilitiaMember rb = restored.militiaOf(b);
        assertNotNull(rb);
        assertEquals("unassigned", rb.priorProfession());
        assertEquals("archer", rb.klass());
    }

    @Test
    void loadRejectsBrokenEntries() {
        FactionWorldData d = new FactionWorldData();
        d.addMilitia(new MilitiaMember(UUID.randomUUID(), "miner", "soldier"));
        var tag = d.save(null);
        var list = tag.getList("militia", 10);
        list.getCompound(0).putString("klass", "");
        FactionWorldData restored = FactionWorldData.load(tag, null);
        assertEquals(0, restored.militia().size());
    }
}
