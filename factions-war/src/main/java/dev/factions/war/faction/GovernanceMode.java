package dev.factions.war.faction;

import javax.annotation.Nullable;

/**
 * Governance mode of a faction (spec 23.1).
 * AUTONOMOUS: the council decides everything, the king observes.
 * MANUAL: council decisions are frozen, only king orders act.
 * MIXED: council acts, king orders take priority.
 */
public enum GovernanceMode {
    AUTONOMOUS,
    MANUAL,
    MIXED;

    /**
     * True when the faction council may take autonomous decisions
     * (job assignment, diplomacy drift, mobilization, caravan dispatch).
     */
    public boolean councilAllowed() {
        return this != MANUAL;
    }

    @Nullable
    public static GovernanceMode parse(String value) {
        if (value == null) {
            return null;
        }
        for (GovernanceMode mode : values()) {
            if (mode.name().equalsIgnoreCase(value.trim())) {
                return mode;
            }
        }
        return null;
    }
}
