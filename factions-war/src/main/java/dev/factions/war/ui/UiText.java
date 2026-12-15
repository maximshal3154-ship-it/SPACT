package dev.factions.war.ui;

import dev.factions.war.chronicle.ChronicleEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure text builders for the UI screens (stage 18). No Minecraft world access,
 * so screen content is unit-testable.
 */
public final class UiText {

    public static final int DAY_TICKS = 24000;

    private UiText() {
    }

    public static String formatTime(long gameTime) {
        return "day " + (gameTime / DAY_TICKS + 1);
    }

    public static List<String> chronicleLines(List<ChronicleEvent> events, int limit) {
        List<String> out = new ArrayList<>();
        if (events == null || limit <= 0) {
            return out;
        }
        int shown = Math.min(events.size(), limit);
        for (int i = events.size() - shown; i < events.size(); i++) {
            ChronicleEvent e = events.get(i);
            StringBuilder sb = new StringBuilder();
            sb.append(formatTime(e.gameTime())).append(" [").append(e.type()).append("] ");
            sb.append(e.message());
            if (!e.participants().isEmpty()) {
                sb.append(" | ").append(String.join(", ", e.participants()));
            }
            if (!e.place().isBlank()) {
                sb.append(" @ ").append(e.place());
            }
            out.add(sb.toString());
        }
        return out;
    }

    public static List<String> diplomacyLines(Map<String, Integer> relations, Map<String, String> names) {
        List<String> out = new ArrayList<>();
        if (relations == null) {
            return out;
        }
        Map<String, Integer> sorted = new TreeMap<>(relations);
        for (Map.Entry<String, Integer> e : sorted.entrySet()) {
            String name = names == null ? null : names.get(e.getKey());
            String label = name == null || name.isBlank() ? e.getKey() : name + " (" + e.getKey() + ")";
            out.add(label + ": " + e.getValue() + " "
                    + dev.factions.war.diplomacy.DiplomacyState.of(e.getValue()).name());
        }
        return out;
    }

    public static String memberLabel(String name, String fallbackId) {
        return name == null || name.isBlank() ? fallbackId : name;
    }
}
