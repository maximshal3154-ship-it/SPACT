package dev.factions.war.diplomacy;

/**
 * Pure union rules (user request — endgame of the civilization struggle):
 * two AI civilizations with a long friendship and no unresolved grudges may
 * merge into one; the smaller is absorbed into the larger.
 */
public final class UnionPolicy {

    private UnionPolicy() {
    }

    public static boolean canUnion(int relation, int unionRelationThreshold,
                                   boolean atWarWithAnyone,
                                   int eitherSideGrudge,
                                   boolean eitherSidePlayerKingdom) {
        if (eitherSidePlayerKingdom) {
            return false;
        }
        if (atWarWithAnyone) {
            return false;
        }
        if (eitherSideGrudge > 0) {
            return false;
        }
        return relation >= unionRelationThreshold;
    }

    /** Returns the ids {absorber, absorbed}: the smaller civilization joins the larger. */
    public static String[] pickAbsorber(String idA, int membersA,
                                        String idB, int membersB) {
        if (membersA >= membersB) {
            return new String[]{idA, idB};
        }
        return new String[]{idB, idA};
    }
}
