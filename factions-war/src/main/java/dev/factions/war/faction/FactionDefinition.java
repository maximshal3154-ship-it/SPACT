package dev.factions.war.faction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data-driven faction preset loaded from {@code data/factionswar/factions/*.json}.
 * Only describes identity and defaults; no new game objects are involved.
 */
public record FactionDefinition(
        String id,
        String name,
        String description,
        int color,
        Map<String, Integer> defaultRelations,
        Map<String, Integer> mobWeights) {

    public FactionDefinition {
        if (id == null || !id.matches("[a-z0-9_]{1,64}")) {
            throw new IllegalArgumentException("Invalid faction definition id: " + id);
        }
        name = name == null || name.isBlank() ? id : name.trim();
        description = description == null ? "" : description.trim();
        color = color & 0xFFFFFF;
        defaultRelations = defaultRelations == null
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(defaultRelations));
        mobWeights = mobWeights == null
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(mobWeights));
    }
}
