package dev.factions.war.job;

/**
 * Professions are NPC assignments backed by real equipment and real work
 * (spec 6). No new entity classes and no profession items.
 */
public enum JobType {
    UNASSIGNED("unassigned", 0, false),
    MINER("miner", 3, false),
    LUMBERJACK("lumberjack", 2, false),
    SMITH("smith", 2, false),
    BUILDER("builder", 2, false),
    FARMER("farmer", 0, true),
    CARRIER("carrier", 1, false),
    ARCHER("archer", 3, false),
    SOLDIER("soldier", 3, false),
    SCOUT("scout", 2, false),
    HUNTER("hunter", 2, false),
    FISHER("fisher", 1, false);

    private final String id;
    private final int wageMultiplier;
    private final boolean producer;

    JobType(String id, int wageMultiplier, boolean producer) {
        this.id = id;
        this.wageMultiplier = wageMultiplier;
        this.producer = producer;
    }

    public String id() {
        return id;
    }

    /** Pay scale: harder and more dangerous work pays more (spec 8.3). */
    public int wageMultiplier() {
        return wageMultiplier;
    }

    /** Producers earn from selling what they make instead of a fixed wage. */
    public boolean isProducer() {
        return producer;
    }

    public static JobType parse(String id) {
        for (JobType t : values()) {
            if (t.id.equalsIgnoreCase(id)) {
                return t;
            }
        }
        return UNASSIGNED;
    }
}
