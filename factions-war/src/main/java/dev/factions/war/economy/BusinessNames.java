package dev.factions.war.economy;

import java.util.List;
import java.util.UUID;

/**
 * Generated shop names (spec 9, 22): "adjective + noun" pairs, deterministic
 * from the owner and position. Internal metadata only — no new content.
 */
public final class BusinessNames {

    private static final List<String> FIRST = List.of(
            "Golden", "Red", "Silver", "Old", "Green", "Iron", "Amber", "Rusty",
            "Sunlit", "Crooked", "Jolly", "Quiet", "Busy", "Little", "Grand",
            "Hungry", "Smoky", "Gilded", "Humble", "Wandering");

    private static final List<String> SECOND = List.of(
            "Hearth", "Barrel", "Lantern", "Anvil", "Plough", "Kettle", "Fox",
            "Owl", "Anchor", "Hammer", "Spoon", "Basket", "Brick", "Cauldron",
            "Loaf", "Spindle", "Bucket", "Cart", "Beehive", "Honeycomb");

    private BusinessNames() {
    }

    public static String forShop(UUID ownerId, int x, int y, int z) {
        long seed = ownerId.getMostSignificantBits()
                ^ (ownerId.getLeastSignificantBits() * 31)
                ^ (x * 961L + y * 31L + z);
        String a = FIRST.get((int) Math.floorMod(seed, FIRST.size()));
        String b = SECOND.get((int) Math.floorMod(seed / FIRST.size(), SECOND.size()));
        return a + " " + b;
    }
}
