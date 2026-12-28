package rotp.addons.twoh.client.overwrite.fx;

/**
 * The numbers of the TWOH time effects, free of rendering so the source contract can hold them: how long the light of a held
 * projectile and of a released one stays, how light the edge of each position echo is, and the square of an aimed area. Sizes
 * are in blocks, times in ticks.
 */
public final class TimeVisualMath {
    /** A hold cleared without firing: its light fades over this many ticks. */
    public static final int HOLD_FADE_TICKS = 4;
    /** A release: what is left where the projectile hung goes over this many ticks. */
    public static final int LEFT_BEHIND_TICKS = 6;
    /** How many ticks of flight the light keeps behind the projectile. */
    public static final int TRAIL_POINTS = 6;
    /** It follows a flight for at most this long, then fades like that of a stopped one. */
    public static final int TRAIL_TICKS = 40;
    public static final int TRAIL_FADE_TICKS = 6;
    /** Without its entity the trail runs on the server's vector for this many ticks only. */
    public static final int TRAIL_BLIND_TICKS = 4;
    /** Held projectiles drawn at once; the oldest goes first. */
    public static final int MAX_HOLDS = 96;
    public static final int MAX_TRAILS = 64;
    /** A hold whose entity this client does not have is dropped after this many ticks. */
    public static final int UNSEEN_TICKS = 3;

    /** The farthest block coordinate a world border allows. */
    public static final int WORLD_EDGE = 30_000_000;

    private TimeVisualMath() {}

    /** The strength of a hold's light {@code since} ticks after it was cleared; 1 before that. */
    public static float holdFade(float since) {
        return since < 0 ? 1F : FxMath.clamp01(1F - since / HOLD_FADE_TICKS);
    }

    /** How much is left where the projectile hung, {@code since} ticks after its release. */
    public static float leftBehind(float since) {
        return FxMath.clamp01(1F - since / LEFT_BEHIND_TICKS);
    }

    /**
     * How many kept points a trail of {@code count} is drawn through before its head. A flying projectile's newest point
     * is where it stands at the end of this tick, ahead of where it is drawn between ticks: the head takes its place.
     */
    public static int trailPoints(int count, boolean flying) {
        return flying && count > 1 ? count - 1 : count;
    }

    /** The trail's fade {@code since} ticks after its flight ended; 1 before that. */
    public static float trailFade(float since) {
        return since < 0 ? 1F : FxMath.clamp01(1F - since / TRAIL_FADE_TICKS);
    }

    /**
     * How strong echo {@code index} of {@code count} (oldest first) is where it has no body to be drawn: the oldest, where
     * Rewind Position lands, the strongest, and each later one a step lighter.
     */
    public static float echoRim(int index, int count) {
        if (count <= 1) {
            return 1F;
        }
        return 1F - 0.45F * index / (count - 1);
    }

    /** The first block of an area {@code radius} chunks around chunk {@code centre} on one axis, inside the world. */
    public static int areaFirstBlock(int centre, int radius) {
        return world(((long) centre - Math.max(0, radius)) * 16);
    }

    /** The block just past an area {@code radius} chunks around chunk {@code centre} on one axis, inside the world. */
    public static int areaEndBlock(int centre, int radius) {
        return world(((long) centre + Math.max(0, radius) + 1) * 16);
    }

    /** A block coordinate held to the world's farthest border, so a very wide area cannot overflow. */
    private static int world(long block) {
        return (int) Math.max(-WORLD_EDGE, Math.min(WORLD_EDGE, block));
    }
}
