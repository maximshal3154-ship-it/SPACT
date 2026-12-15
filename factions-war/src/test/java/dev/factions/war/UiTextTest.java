package dev.factions.war;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.ui.UiText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiTextTest {

    @Test
    void dayIsComputedFromGameTime() {
        assertEquals("day 1", UiText.formatTime(0));
        assertEquals("day 1", UiText.formatTime(23999));
        assertEquals("day 2", UiText.formatTime(24000));
        assertEquals("day 11", UiText.formatTime(10 * 24000 + 5));
    }

    @Test
    void chronicleLinesShowNewestEventsWithinLimit() {
        List<ChronicleEvent> events = List.of(
                new ChronicleEvent(0, "founding", "faction.founded", List.of("a"), "10 64 10"),
                new ChronicleEvent(24000, "war_declared", "faction.war_declared", List.of("a", "b"), ""),
                new ChronicleEvent(48000, "battle", "faction.battle", List.of(), ""));
        List<String> lines = UiText.chronicleLines(events, 2);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("day 2"));
        assertTrue(lines.get(0).contains("[war_declared]"));
        assertTrue(lines.get(0).contains("a, b"));
        assertTrue(lines.get(1).startsWith("day 3"));

        assertTrue(UiText.chronicleLines(events, 0).isEmpty());
        assertTrue(UiText.chronicleLines(null, 5).isEmpty());
    }

    @Test
    void diplomacyLinesAreSortedAndUseNames() {
        List<String> lines = UiText.diplomacyLines(
                Map.of("b_faction", -80, "a_faction", 20),
                Map.of("a_faction", "Alpha", "b_faction", "Beta"));
        assertEquals(2, lines.size());
        assertEquals("Alpha (a_faction): 20 PEACE", lines.get(0));
        assertEquals("Beta (b_faction): -80 WAR", lines.get(1));
    }

    @Test
    void diplomacyFallsBackToFactionId() {
        List<String> lines = UiText.diplomacyLines(Map.of("loner", 0), Map.of());
        assertEquals("loner: 0 NEUTRAL", lines.get(0));
    }
}
