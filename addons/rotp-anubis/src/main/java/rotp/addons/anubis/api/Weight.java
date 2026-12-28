package rotp.addons.anubis.api;

/** How much a holder weighs with the sword, from the least to the most. The best of what a holder has counts. */
public enum Weight {
    /** Anybody: it can be held and struggled with, never tamed. */
    NONE,
    /** Its hold on them grows more slowly. */
    SLOWS,
    /** It obeys while their Resolve lasts. */
    WHILE_RESOLVED,
    /** It can be tamed by a long trial. */
    LONG_TRIAL,
    /** It can be tamed by a short trial. */
    SHORT_TRIAL,
    /** It resists them once, then it is theirs. */
    RIVAL,
    /** It bows as they draw it. */
    AT_ONCE;

    public boolean atLeast(Weight other) {
        return compareTo(other) >= 0;
    }

    public static Weight better(Weight first, Weight second) {
        return first.atLeast(second) ? first : second;
    }
}
