package dev.factions.war.diplomacy;

import javax.annotation.Nullable;

/**
 * Derives chronicle-worthy diplomatic transitions from a relation change
 * (spec 21, 28): war declared, peace made, alliance formed or broken. Pure
 * logic so thresholds stay testable without registries.
 */
public final class StateTransition {

    private final DiplomacyState before;
    private final DiplomacyState after;

    private StateTransition(DiplomacyState before, DiplomacyState after) {
        this.before = before;
        this.after = after;
    }

    public static StateTransition of(DiplomacyState before, DiplomacyState after) {
        return new StateTransition(before, after);
    }

    public DiplomacyState before() {
        return before;
    }

    public DiplomacyState after() {
        return after;
    }

    public boolean changed() {
        return before != after;
    }

    /** Chronicle message key for the transition, or null when not newsworthy. */
    @Nullable
    public String chronicleKey() {
        if (after == DiplomacyState.WAR && before != DiplomacyState.WAR) {
            return "faction.war";
        }
        if (before == DiplomacyState.WAR && after != DiplomacyState.WAR) {
            return "faction.peace";
        }
        if (after == DiplomacyState.ALLIANCE && before != DiplomacyState.ALLIANCE) {
            return "faction.alliance";
        }
        if (before == DiplomacyState.ALLIANCE && after != DiplomacyState.ALLIANCE) {
            return "faction.alliance_ended";
        }
        return null;
    }
}
