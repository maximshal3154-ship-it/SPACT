package dev.factions.war.military;

/**
 * In-memory state of one running battle between two factions (spec 19).
 * Side A is the lexicographically smaller faction id. Headcounts are updated
 * per pass; a drop since the last pass counts as casualties.
 */
public class Battle {

    private static final int DISENGAGE_PASSES = 5;

    private final long startedAt;
    private int aliveA;
    private int aliveB;
    private int casualtiesA;
    private int casualtiesB;
    private boolean retreatedA;
    private boolean retreatedB;
    private int passesWithoutContact;

    public Battle(long startedAt, int aliveA, int aliveB) {
        this.startedAt = startedAt;
        this.aliveA = Math.max(0, aliveA);
        this.aliveB = Math.max(0, aliveB);
    }

    public long startedAt() {
        return startedAt;
    }

    public int aliveA() {
        return aliveA;
    }

    public int aliveB() {
        return aliveB;
    }

    public int casualtiesA() {
        return casualtiesA;
    }

    public int casualtiesB() {
        return casualtiesB;
    }

    public boolean retreatedA() {
        return retreatedA;
    }

    public boolean retreatedB() {
        return retreatedB;
    }

    /** Applies new headcounts; shrinking counts are recorded as casualties. */
    public void updateCounts(int a, int b) {
        a = Math.max(0, a);
        b = Math.max(0, b);
        if (a < aliveA) {
            casualtiesA += aliveA - a;
        }
        if (b < aliveB) {
            casualtiesB += aliveB - b;
        }
        aliveA = a;
        aliveB = b;
    }

    public void onContact() {
        passesWithoutContact = 0;
    }

    /** Returns true when the sides lost each other for good. */
    public boolean onNoContact() {
        return ++passesWithoutContact >= DISENGAGE_PASSES;
    }

    public void markRetreated(boolean sideA) {
        if (sideA) {
            retreatedA = true;
        } else {
            retreatedB = true;
        }
    }

    public boolean bothRetreated() {
        return retreatedA && retreatedB;
    }

    public int moraleA() {
        return BattlePolicy.morale(aliveA, aliveB, casualtiesA, casualtiesB);
    }

    public int moraleB() {
        return BattlePolicy.morale(aliveB, aliveA, casualtiesB, casualtiesA);
    }
}
