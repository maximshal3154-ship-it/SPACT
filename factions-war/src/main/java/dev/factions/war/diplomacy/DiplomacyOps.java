package dev.factions.war.diplomacy;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.faction.FactionSaveData;

import java.util.List;

/**
 * Single entry point for relation changes (spec 21): every mutation goes
 * through here so crossing a diplomatic state boundary lands in the world
 * chronicle exactly once, no matter which system moved the value.
 */
public final class DiplomacyOps {

    private DiplomacyOps() {
    }

    /** Applies a relative change and records chronicle on state transitions. */
    public static int adjust(FactionSaveData data, String a, String b, int delta, long gameTime) {
        DiplomacyState before = data.diplomacy().state(a, b);
        int value = data.diplomacy().changeRelation(a, b, delta);
        recordTransition(data, a, b, before, DiplomacyState.of(value), gameTime);
        return value;
    }

    /** Applies an absolute value (commands) and records chronicle on transitions. */
    public static void set(FactionSaveData data, String a, String b, int value, long gameTime) {
        DiplomacyState before = data.diplomacy().state(a, b);
        data.diplomacy().setRelation(a, b, value);
        recordTransition(data, a, b, before, DiplomacyState.of(value), gameTime);
    }

    private static void recordTransition(FactionSaveData data, String a, String b,
                                         DiplomacyState before, DiplomacyState after, long gameTime) {
        String key = StateTransition.of(before, after).chronicleKey();
        if (key == null) {
            return;
        }
        String type = switch (key) {
            case "faction.war" -> ChronicleEvent.TYPE_WAR_DECLARED;
            case "faction.peace" -> ChronicleEvent.TYPE_PEACE_MADE;
            default -> ChronicleEvent.TYPE_TREATY;
        };
        data.addChronicleEvent(new ChronicleEvent(gameTime, type, key, List.of(a, b), ""));
    }
}
