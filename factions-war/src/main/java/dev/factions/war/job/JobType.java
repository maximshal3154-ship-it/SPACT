package dev.factions.war.job;

/**
 * Professions are NPC assignments backed by real equipment and real work
 * (spec 6). No new entity classes and no profession items.
 */
public enum JobType {
    UNASSIGNED("unassigned"),
    MINER("miner"),
    LUMBERJACK("lumberjack"),
    FARMER("farmer");

    private final String id;

    JobType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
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
