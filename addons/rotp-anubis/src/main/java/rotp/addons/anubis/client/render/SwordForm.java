package rotp.addons.anubis.client.render;

import rotp.addons.anubis.api.SwordPart;

/**
 * The numbers that hang on the length and the bow of our own sword, and there are no others: whoever changes its model looks at them
 * again. It is nearly straight, its bow a fortieth of its length. Everything else goes by the points of the model
 * ({@link BladeShapes}).
 */
public final class SwordForm {
    /** Where it breaks, from the guard to the point: the back of it, for the edge breaks one row of texels nearer to the guard. */
    static final float BREAKS_AT_SHARE = 0.51F;
    /** How much of its back shines when the spirit is calm: as far as it would break. */
    public static final float SHINES_WHEN_CALM_SHARE = BREAKS_AT_SHARE;
    public static final float SHINES_IN_REST_SHARE = 0.19F;
    /** That light has three tones, 5, 7 and 7 rows of texels from the guard on: where each ends, as a share of what shines. */
    static final float[] TONES_END_AT_SHARE = {5 / 19F, 12 / 19F, 1};
    /** Where another blade lies across it while the spirit goes over, as the clip holds them. */
    static final float CROSSED_AT_SHARE = 0.42F;

    // In the ground: how far the line from the hand to the point leans. The bow makes the hilt stand six degrees steeper than that.
    static final float LEANS_DEGREES = 15;
    /** A stump finds less hold. */
    static final float STUMP_LEANS_DEGREES = 25;

    // In the ruin: the line from the end of the scabbard to its mouth, on the edge of its rest. It shows its flat side to whoever comes in.
    static final float SCABBARD_UP_DEGREES = 58.7F;
    static final float SCABBARD_ROLLED_DEGREES = 39.6F;
    static final float SCABBARD_IN_THE_SAND_BLOCKS = 0.04F;

    private SwordForm() {}

    /** How much of what is between the hand and the point is in the ground when it stands there: a hand's breadth of the whole one. */
    static float inTheGroundShare(SwordPart part) {
        return switch (part) {
            case WHOLE -> 5 / 23F;
            case HILT -> 2 / 13F;
            case POINT -> 3 / 9F;
        };
    }
}
