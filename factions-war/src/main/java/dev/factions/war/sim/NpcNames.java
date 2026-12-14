package dev.factions.war.sim;

import dev.factions.war.member.MemberProfile;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Personal names for NPCs (spec 22). Names are internal profile metadata, not
 * new game content: no items, blocks or entities are added. A name is picked
 * once, deterministically from the entity UUID, and persisted in the profile.
 */
public final class NpcNames {

    private static final List<String> NAMES = List.of(
            "Aldric", "Bevan", "Cedric", "Doran", "Edwin", "Fenn", "Garrik", "Hamond",
            "Ivo", "Joric", "Kellen", "Loreth", "Maric", "Nyle", "Orwin", "Perrin",
            "Quill", "Roderic", "Soren", "Tovan", "Ulric", "Varden", "Wystan", "Yorick",
            "Alda", "Brielle", "Cara", "Delia", "Esme", "Freya", "Gilda", "Hessa",
            "Ines", "Juna", "Katrin", "Leona", "Mira", "Nessa", "Oleth", "Petra",
            "Rhea", "Sela", "Thera", "Ulla", "Vera", "Wren", "Ysolde", "Zara");

    private static final List<String> SURNAMES = List.of(
            "Ashdown", "Barrow", "Coalhand", "Duskmere", "Elmsworth", "Fielder",
            "Grimble", "Harrow", "Ironwood", "Kettleby", "Loam", "Mossgrove",
            "Nettlebed", "Oakhurst", "Pinefall", "Quarryman", "Ryefield", "Stonemantle",
            "Thatcher", "Underhill", "Vetcher", "Weaver", "Yarrow");

    private NpcNames() {
    }

    /** Full name for a UUID: "Name Surname", deterministic. */
    public static String forUuid(UUID id) {
        long seed = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        String first = NAMES.get((int) Math.floorMod(seed, NAMES.size()));
        String last = SURNAMES.get((int) Math.floorMod(seed / NAMES.size(), SURNAMES.size()));
        return first + " " + last;
    }

    /**
     * Assigns a name to the profile once; later calls keep the stored name.
     * Returns the effective name (never null for a valid profile).
     */
    public static String ensure(@Nullable MemberProfile profile, UUID entityId) {
        if (profile == null) {
            return "Unknown";
        }
        if (profile.name() == null || profile.name().isBlank()) {
            profile.setName(forUuid(entityId));
        }
        return profile.name();
    }
}
