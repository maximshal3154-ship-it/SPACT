package dev.factions.war.faction;

import java.util.Objects;

/**
 * Stable internal identifier of a faction. Pure data, no game object.
 */
public record FactionId(String value) {

    public FactionId {
        Objects.requireNonNull(value, "value");
        value = value.trim().toLowerCase();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Faction id must not be empty");
        }
        if (!value.matches("[a-z0-9_]{1,64}")) {
            throw new IllegalArgumentException(
                    "Faction id must match [a-z0-9_]{1,64}, got: " + value);
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
