package dev.factions.war.colony;

/**
 * The four colony kinds requested by the user (spec 14.1): production,
 * mining, agricultural and universal outposts founded by the faction AI.
 */
public enum ColonyType {
    PRODUCTION,
    MINING,
    AGRICULTURAL,
    UNIVERSAL;

    @javax.annotation.Nullable
    public static ColonyType parse(String value) {
        if (value == null) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
