package rotp.addons.anubis.client.fx;

/** What has just happened to a sword and can be seen on it for a while. */
public enum Moment {
    DRAWN(8),
    /** It stood in the ground with its blade out, and has come from there into this hand. */
    TAKEN_UP(8),
    SHEATHED(8),
    /** Put away while it pulls: it stops half way before it goes home. */
    SHEATHED_AGAINST_ITS_WILL(14),
    /** It will not come out. */
    STUCK(8),
    LEARNT(9),
    PARRIED(8),
    GUARD_ENDS(4),
    /** A fit is near: until it comes, or the danger has passed. */
    FIT_COMING(70),
    /** The holder has wrung something from it in a fit. */
    STRUGGLES(6),
    TAMED(48),
    /** Two blades are crossed, and it is on its way over. */
    CROSSING(40),
    /** They part again, whether it has gone over or not. */
    UNCROSSED(7),
    /** It lives in this sword now. */
    MOVED_OVER(30),
    /** The blade has come into this hand out of another, without anybody seeing it on its way. */
    HANDED_OVER(5),
    /** Two palms have closed on the blade, and nothing moves any more. */
    CAUGHT(4),
    /** Half of the blade is gone. Whoever it lets go of then still stands there with the rest of it in hand for so long. */
    BROKEN(26),
    /** A wisp of smoke rises from what is left of it. */
    SMOKES(52),
    /** It is whole again. */
    MENDED(8);

    /** So long before the end of either way home the guard meets the mouth of the scabbard. */
    public static final int AFTER_THE_CLICK_TICKS = 2;
    /** Before the stroke out of the scabbard the guard clicks out of its mouth, after this share of the wind-up. */
    public static final float DRAW_SLASH_CLICK_SHARE = 8 / 11F;
    /** The blow and the news that the sword knows it now come one after the other. */
    public static final int STRIKER_KNOWN_AFTER_TICKS = 1;

    private final int ticks;

    Moment(int ticks) {
        this.ticks = ticks;
    }

    public int ticks() {
        return ticks;
    }
}
