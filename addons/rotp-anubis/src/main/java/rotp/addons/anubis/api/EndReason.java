package rotp.addons.anubis.api;

/**
 * Why something between the spirit and its holder ends. Each reason says how far it reaches; a wider end takes the
 * narrower ones with it.
 */
public enum EndReason {
    // The fit is over, the sword stays drawn.
    STRUGGLED_FREE(Reach.FIT),
    TIME_UP(Reach.FIT),
    TARGET_GONE(Reach.FIT),
    LOW_HEALTH(Reach.FIT),
    IN_WATER(Reach.FIT),
    STUNNED(Reach.FIT),
    /** The holder has become somebody whom nothing can take, or the server does not allow it any more. */
    NOT_ALLOWED(Reach.FIT),

    // The Stand has to give it back.
    TAKEN_BACK(Reach.LOAN),
    STAND_AWAY(Reach.LOAN),
    STAND_CHANGED(Reach.LOAN),
    OUT_OF_RANGE(Reach.LOAN),
    CHANGED_DIMENSION(Reach.LOAN),

    // The sword and its holder part.
    SHEATHED(Reach.GRIP),
    /** It lies in no hand of the holder any more. */
    LEFT_HAND(Reach.GRIP),
    /** Knocked out of their hand, or out of that of their Stand. */
    DISARMED(Reach.GRIP),
    /** The blade has snapped, and they have the half with the grip. */
    BROKEN(Reach.GRIP),
    DIED(Reach.GRIP),
    /** Logged out, or unloaded with their chunk: a bare sword in their own hand stays bare. */
    LEFT_WORLD(Reach.GRIP),
    /** The spirit does not live in it any more: it can be found in the desert again, or has all of itself in another sword. */
    WENT_BACK(Reach.GRIP);

    /** How much ends, from the least to the most. */
    public enum Reach { FIT, LOAN, GRIP }

    private final Reach reach;

    EndReason(Reach reach) {
        this.reach = reach;
    }

    public Reach reach() {
        return reach;
    }

    public boolean endsLoan() {
        return reach.compareTo(Reach.LOAN) >= 0;
    }

    public boolean endsGrip() {
        return reach == Reach.GRIP;
    }
}
