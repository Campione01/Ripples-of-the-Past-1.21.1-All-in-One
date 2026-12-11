package rotp.addons.twoh.client.overwrite.fx;

/** What a change of the synced body size layer is, for {@link SizeFx}: nothing, larger, smaller, or back to ×1. Pure. */
public enum SizeChange {
    NONE, GROW, SHRINK, RESTORE;

    /** A size change smaller than this is the easing or a rounding, not a write. */
    public static final float NOTICE = 0.01F;
    /** A move this long in the tick a body grew is the server's push to open space. */
    public static final double PUSHED = 0.6;

    public static SizeChange of(float before, float after) {
        if (Math.abs(after - before) < NOTICE) {
            return NONE;
        }
        if (Math.abs(after - 1.0F) < NOTICE) {
            return RESTORE;
        }
        return after > before ? GROW : SHRINK;
    }

    /** Whether a growth moved the body far enough to be the push out of blocks. */
    public boolean pushed(double moved) {
        return this == GROW && moved > PUSHED;
    }

    /** The ring's radius around a body of this width. */
    public static double radius(float width) {
        return width * 0.6 + 0.3;
    }
}
