package rotp.addons.twoh.client.canonfx.bend;

/**
 * How the show of a first mark goes, as the owner chose it (sheet 152b, first look): the target's own colours run into each
 * other inside its own outline, most about the place struck, and come calmly back; one thin black crack lies on its surface;
 * a hair-thin arc and a shred of dark indigo at the fist. The body itself is not dyed. Times in seconds since the touch, lengths in blocks, "sizes" in
 * {@link #bodySize}. Not client-only, so that the game-test server can check it.
 */
public final class MarkShow {
    public static final float SECONDS = 0.88F;

    /** The slow turn round the point struck. */
    static final float TURN_RADIANS = (float) Math.toRadians(120.0);
    /** How far a marbling carries a colour at the most, and how far it is from fold to fold, in sizes. */
    static final float FOLD_SIZES = 0.085F;
    static final float WAVE_SIZES = 0.40F;
    /** How much of the marbling is left far from the point struck. */
    static final float FAR = 0.32F;
    /** At the point struck. */
    static final float DRAW_IN = 0.18F;
    /** The picture is smeared along its way by this share of it, to both sides. */
    static final float BLUR = 0.035F;
    /** Of the marbling's noise, in waves. */
    static final float DRIFT_PER_SECOND = 0.30F;

    /** How far beside the outline the air trembles, and by how much at the most. Nothing farther out moves. */
    static final float AIR_BLOCKS = 0.045F;
    static final float TREMBLE_BLOCKS = 0.016F;

    /** From so far within the outline on, nothing depends on how far it is: the margins of bend_flows.fsh. */
    static final float OUTLINE_BLOCKS = 0.13F;

    /** The body of the sheet, a cow. */
    static final float SHEET_SIZE = 1.2F;
    private static final double PLAYER_VOLUME = 0.6 * 0.6 * 1.8;
    private static final double SMALLEST = 0.55;
    private static final double LARGEST = 2.8;

    private MarkShow() {}

    /** 1 for a player's body, 0.55 for a chicken's, 2.8 for a ghast's and any larger one. {@code width, height}: in blocks. */
    public static float bodySize(double width, double height) {
        return (float) Math.clamp(Math.cbrt(width * width * height / PLAYER_VOLUME), SMALLEST, LARGEST);
    }

    /** What is left of the margins at the outline, which a body smaller than a player's would be all margin of, 0 to 1. */
    static float margin(float size) {
        return Math.min(size, 1.0F);
    }

    /** How far the colours have run, 0 to 1: up by 0.12 s, its height to 0.25, then calmly back. */
    static float strength(float t) {
        return smooth(0.0F, 0.12F, t) * (1.0F - smooth(0.25F, 0.87F, t));
    }

    /** How far from the point struck they have begun to run, in blocks. */
    static float front(float t, float size) {
        return size * (0.2F + 3.4F * Math.clamp(t / 0.12F, 0.0F, 1.0F));
    }

    /** How open the crack is, 0 to 1; it closes with the rest. */
    static float opened(float t) {
        return 1.0F - smooth(0.25F, 0.86F, t);
    }

    /** How much of its length it has, 0 to 1: there at once, and it closes from its tips. */
    static float reach(float t) {
        return smooth(-0.03F, 0.13F, t) * (0.30F + 0.70F * opened(t));
    }

    /** The arc at the fist, 0 to 1. */
    static float spark(float t) {
        return smooth(-0.02F, 0.02F, t) * (1.0F - smooth(0.06F, 0.12F, t));
    }

    /** The shred of dark indigo at the lower edge of the fist, 0 to 1: from 0.05 to 0.25 s. */
    static float ink(float t) {
        return smooth(0.02F, 0.07F, t) * (1.0F - smooth(0.15F, 0.26F, t));
    }

    static int arcTick(float t) {
        return Math.clamp((int) (t * 20.0F), 0, MarkPaths.ARC_TICKS - 1);
    }

    static float smooth(float from, float to, float t) {
        float s = Math.clamp((t - from) / (to - from), 0.0F, 1.0F);
        return s * s * (3.0F - 2.0F * s);
    }
}
