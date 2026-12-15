package dev.factions.war;

import dev.factions.war.ui.FactionUiPayload;
import dev.factions.war.ui.MapData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapDataTest {

    @Test
    void dotsSkipFactionsWithoutCapital() {
        List<FactionUiPayload.Dot> dots = MapData.dots(List.of(
                new MapData.Point("a", "Alpha", 0xCCCCCC, "minecraft:overworld", 100, -200),
                new MapData.Point("b", "Beta", 0xCC4444, "minecraft:overworld", null, null)));
        assertEquals(1, dots.size());
        assertEquals("Alpha", dots.get(0).label());
        assertEquals(100, dots.get(0).x());
        assertEquals(0xFFCCCCCC, dots.get(0).color());
    }

    @Test
    void warLinesOnlyForWarRelationsInSameDimension() {
        Map<String, MapData.Point> points = Map.of(
                "a", new MapData.Point("a", "Alpha", 0xCCCCCC, "minecraft:overworld", 0, 0),
                "b", new MapData.Point("b", "Beta", 0xCC4444, "minecraft:overworld", 100, 100),
                "c", new MapData.Point("c", "Gamma", 0x44CC44, "minecraft:the_nether", 0, 50));
        List<FactionUiPayload.WarLine> lines = MapData.warLines(List.of(
                new MapData.Pair("a", "b", -60),
                new MapData.Pair("a", "b", -59),
                new MapData.Pair("a", "c", -100),
                new MapData.Pair("a", "missing", -100)),
                points);
        assertEquals(1, lines.size());
        assertEquals(0, lines.get(0).x1());
        assertEquals(100, lines.get(0).x2());
        assertEquals(MapData.WAR_LINE_COLOR, lines.get(0).color());
    }

    @Test
    void solidColorForcesAlpha() {
        assertEquals(0xFFCCCCCC, MapData.solidColor(0xCCCCCC));
        assertEquals(0xFF00AA33, MapData.solidColor(0x0000AA33));
        assertTrue((MapData.solidColor(0x123456) & 0xFF000000) != 0);
    }
}
