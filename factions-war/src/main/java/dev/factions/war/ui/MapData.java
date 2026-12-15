package dev.factions.war.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pure map-screen data (spec 29): capital dots and war front lines, derived
 * from faction capitals and diplomacy relations. No world access.
 */
public final class MapData {

    public static final int WAR_LINE_COLOR = 0xFF3333;
    public static final int WAR_RELATION_THRESHOLD = -60;

    private MapData() {
    }

    public record Point(String id, String name, int color, String dimension, Integer x, Integer z) {
    }

    public record Pair(String a, String b, int relation) {
    }

    public static List<FactionUiPayload.Dot> dots(List<Point> points) {
        List<FactionUiPayload.Dot> out = new ArrayList<>();
        if (points == null) {
            return out;
        }
        for (Point p : points) {
            if (p.x() != null && p.z() != null) {
                out.add(new FactionUiPayload.Dot(p.x(), p.z(), solidColor(p.color()), p.name()));
            }
        }
        return out;
    }

    public static List<FactionUiPayload.WarLine> warLines(List<Pair> pairs, Map<String, Point> pointsById) {
        List<FactionUiPayload.WarLine> out = new ArrayList<>();
        if (pairs == null || pointsById == null) {
            return out;
        }
        for (Pair pair : pairs) {
            if (pair.relation() > WAR_RELATION_THRESHOLD) {
                continue;
            }
            Point a = pointsById.get(pair.a());
            Point b = pointsById.get(pair.b());
            if (a == null || b == null || a.x() == null || a.z() == null
                    || b.x() == null || b.z() == null) {
                continue;
            }
            if (a.dimension() == null || !a.dimension().equals(b.dimension())) {
                continue;
            }
            out.add(new FactionUiPayload.WarLine(a.x(), a.z(), b.x(), b.z(), WAR_LINE_COLOR));
        }
        return out;
    }

    public static int solidColor(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }
}
