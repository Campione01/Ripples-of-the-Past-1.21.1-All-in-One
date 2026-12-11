package rotp.addons.scarymonsters.vision;

import java.util.UUID;

/**
 * The sight of the full Dinosaur Form (owner, 2026-11-24, after Steel Ball Run: Scary Monsters' dinosaurs see only what
 * moves). A creature is seen while it moves: its body travels, or its head, look or body turns, or it swings an arm.
 * It stays seen for {@link #LINGER_TICKS} after it stops, so a pause between two steps is not stillness; one that has
 * not moved since it came into view, or for longer, is not drawn. A seen creature that a sight line from the eyes
 * reaches gets the outline. Pure decisions, so they can be checked without a game.
 */
public final class MotionVisionRules {
    /** Blocks per tick a creature has to travel; entity positions travel in 1/4096 block steps. */
    public static final double POSITION_EPSILON = 0.002D;
    /** Degrees per tick its head, look or body has to turn; rotations travel in 360/256 degree steps. */
    public static final float ANGLE_EPSILON = 0.5F;
    /** Ticks a creature stays seen after its last motion. */
    public static final int LINGER_TICKS = 10;
    /** The last motion of a creature that has not moved since it came into view. */
    public static final long NEVER = Long.MIN_VALUE;
    /** Blocks around the player within which creatures are tracked at all; farther ones are left as they are. */
    public static final double TRACK_RANGE = 128.0D;
    /** Blocks from the eyes within which a seen creature can be outlined. */
    public static final double OUTLINE_RANGE = 48.0D;
    /** The most creatures outlined at once, the nearest first: the sight lines are cast once a tick for these. */
    public static final int MAX_OUTLINED = 32;
    /** The theme's cyan-blue (the Dragon Form vignette is #00AFAF), bright enough to read on any ground. */
    public static final int OUTLINE_RGB = 0x22D3EE;
    /** The outline's width in pixels on a 1080-line framebuffer; it scales with the framebuffer, in whole pixels. */
    public static final int OUTLINE_PIXELS_AT_1080 = 3;
    public static final int MIN_OUTLINE_PIXELS = 2;
    public static final int MAX_OUTLINE_PIXELS = 8;

    private MotionVisionRules() {}

    /**
     * The creator's view (owner 2026-11-25: 「轉化的恐龍…在…駭人惡獸玩家眼裏自帶相應主題色輪廓且可穿牆顯示」): the sight never
     * hides the viewer's own dinosaurs, still or not. Either id may be null.
     */
    public static boolean ownDinosaur(UUID viewer, UUID owner) {
        return viewer != null && viewer.equals(owner);
    }

    /** Whether one tick's change of a creature is motion. */
    public static boolean moved(double dx, double dy, double dz, float headYawDelta, float pitchDelta,
            float bodyYawDelta, boolean swinging) {
        return dx * dx + dy * dy + dz * dz > POSITION_EPSILON * POSITION_EPSILON
                || Math.abs(headYawDelta) > ANGLE_EPSILON
                || Math.abs(pitchDelta) > ANGLE_EPSILON
                || Math.abs(bodyYawDelta) > ANGLE_EPSILON
                || swinging;
    }

    /** The turn from one angle to another in degrees, the short way round, in [-180, 180). */
    public static float angleDelta(float from, float to) {
        float delta = (to - from) % 360.0F;
        if (delta >= 180.0F) delta -= 360.0F;
        if (delta < -180.0F) delta += 360.0F;
        return delta;
    }

    /** Whether a creature whose last motion was at {@code lastMotion} is seen at tick {@code now}. */
    public static boolean seen(long now, long lastMotion) {
        return lastMotion != NEVER && now - lastMotion <= LINGER_TICKS;
    }

    /** Whether a seen creature at that squared distance from the eyes, with a clear sight line or not, is outlined. */
    public static boolean outlined(boolean seen, double distanceSqr, boolean sightLineClear) {
        return seen && sightLineClear && distanceSqr <= OUTLINE_RANGE * OUTLINE_RANGE;
    }

    /** The outline's width for a framebuffer of that height. */
    public static int outlinePixels(int framebufferHeight) {
        int pixels = Math.round(OUTLINE_PIXELS_AT_1080 * Math.max(framebufferHeight, 1) / 1080.0F);
        return Math.max(MIN_OUTLINE_PIXELS, Math.min(MAX_OUTLINE_PIXELS, pixels));
    }
}
