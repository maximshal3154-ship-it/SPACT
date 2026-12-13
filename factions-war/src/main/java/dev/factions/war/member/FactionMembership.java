package dev.factions.war.member;

import com.mojang.serialization.Codec;

/**
 * Data attachment carried by vanilla entities to mark faction membership.
 * Attaching data to existing mobs is exactly what the project rules allow:
 * no new entity types, no new items (spec 2.1, 4.1).
 */
public record FactionMembership(String factionId) {

    public static final FactionMembership NONE = new FactionMembership("");

    public static final Codec<FactionMembership> CODEC =
            Codec.STRING.xmap(FactionMembership::new, FactionMembership::factionId);

    public boolean present() {
        return factionId != null && !factionId.isEmpty();
    }
}
