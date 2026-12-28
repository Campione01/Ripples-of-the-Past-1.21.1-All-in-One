package rotp.addons.novemberrain.client;

import javax.annotation.Nullable;

/**
 * One November Rain Stand's movement poses over time (NovemberRainStandPoses), from what the client sees each tick: where
 * the Stand is (its Mode), whether it acts, and how fast it crosses the ground. No game classes, so the contract test
 * drives it. Frames between ticks ask again and get the same answer, which ticksAt carries on to the frame.
 *
 * <ul>
 * <li>Detached on the ground and moving: walk_in, then the walk cycle at the Stand's speed (STRIDE a tick plays it at its
 * own pace, where the feet do not slide; backing away plays it backwards). Standing still on the ground: the Stand's own
 * idle.
 * <li>That idle breathes, and the ways in start at rest: a way in wanted in the middle of a breath takes the idle over at
 * its time (IDLE), brings it to its nearest rest key (0, 4 or 8 s) within a tick, and starts there.
 * <li>Detached anywhere else: hover_in, then the hover loop. Being recalled: return_in (return_in_hover from the hover),
 * then the glide loop.
 * <li>A loop that ends first settles on its nearest key that a way out starts from (the walk on its nearest tick, the
 * hover on its 0, 4 or 8 s key, the glide on its 0, 0.5 or 1 s key), then plays that way out; the ways out end at rest,
 * where the next way in starts. A way in or out always plays to its end.
 * <li>While the Stand acts, its action's clip shows (NONE); afterwards the poses start again from rest.
 * <li>A user's jump does not lift a walking Stand into the hover: the ground has to be gone for AIR_GRACE ticks.
 * </ul>
 */
public final class NovemberRainMoveTrack {
    public enum Mode { NONE, GROUND, AIR, RETURN }

    public enum Clip {
        NONE(null, 0, false),
        /** The skin's own idle again, in this file so that the add-on can play it. */
        IDLE("idle", 160, true),
        WALK_IN("walk_in", 3, false),
        WALK("walk", 8, true),
        /** One clip for each tick of the walk it starts from: walk_out_a (tick 0) to walk_out_h (tick 7). */
        WALK_OUT("walk_out_", 3, false),
        HOVER_IN("hover_in", 6, false),
        HOVER("hover", 160, true),
        HOVER_OUT("hover_out", 6, false),
        RETURN_IN("return_in", 4, false),
        RETURN_IN_HOVER("return_in_hover", 4, false),
        RETURN("return", 20, true),
        RETURN_OUT("return_out", 5, false);

        /** The clip's name in november_rain_moves.animation.json (WALK_OUT: the prefix). */
        @Nullable public final String clipName;
        /** Its length in ticks: a loop's cycle, a way in or out's whole length. */
        public final int ticks;
        public final boolean loop;

        Clip(@Nullable String clipName, int ticks, boolean loop) {
            this.clipName = clipName;
            this.ticks = ticks;
            this.loop = loop;
        }
    }

    /**
     * @param time     ticks into the clip at the tick (a loop: its loop time)
     * @param rate     how far the clip moves on by the next tick, in its ticks
     * @param outPhase WALK_OUT only: the walk's tick it starts from
     */
    public record Shown(Clip clip, float time, float rate, int outPhase) {
        public static final Shown NONE = new Shown(Clip.NONE, 0F, 0F, 0);

        @Nullable
        public String clipName() {
            return clip == Clip.WALK_OUT ? clip.clipName + OUT_LETTERS.charAt(outPhase) : clip.clipName;
        }

        /** Ticks into the clip partialTick (0 to 1) after the tick. */
        public float ticksAt(float partialTick) {
            float t = time + partialTick * rate;
            if (!clip.loop) {
                return t;
            }
            t %= clip.ticks;
            return t < 0F ? t + clip.ticks : t;
        }
    }

    public static final String OUT_LETTERS = "abcdefgh";
    /** Speed (blocks a tick over STRIDE) at which the Stand counts as moving, and the range the walk plays at. */
    public static final double MOVING_RATIO = 0.12D;
    public static final float MIN_RATE = 0.35F;
    public static final float MAX_RATE = 1.25F;
    /** Ticks without movement before the walk ends. */
    public static final int STILL_TICKS = 3;
    /** Ticks the ground must be gone before a walking Stand takes the hover. */
    public static final int AIR_GRACE = 10;
    /** How fast a loop settles on its way-out key, in its ticks a tick. */
    public static final float WALK_SETTLE = 1F;
    public static final float HOVER_SETTLE = 20F;
    public static final float RETURN_SETTLE = 5F;
    public static final float IDLE_SETTLE = 40F;
    /**
     * The loop times the ways out start from: every tick of the walk, the hover's 0, 4 and 8 s, the glide's 0, 0.5, 1 s;
     * and the idle's rest poses at 0, 4 and 8 s, where the ways in start.
     */
    public static final float IDLE_KEYS = 80F;
    public static final float WALK_KEYS = 1F;
    public static final float HOVER_KEYS = 80F;
    public static final float RETURN_KEYS = 10F;
    private static final int NEVER = Integer.MIN_VALUE;
    private static final int MAX_STEP = 20;

    private Clip clip = Clip.NONE;
    private int start;
    private float loopTime;
    private float velocity;
    private float settleTarget = Float.NaN;
    private int outPhase;
    private Mode mode = Mode.NONE;
    private int airSince = NEVER;
    private boolean moving;
    private boolean backwards;
    private int stillTicks;
    private int lastTick = NEVER;
    private Shown shown = Shown.NONE;

    /**
     * @param raw        where the Stand is now
     * @param acting     the Stand does something else (an action), whose own clip shows
     * @param speedRatio how far the Stand crossed the ground over the last tick, over STRIDE; negative when it backed
     *                   away from where its body faces
     * @param idleTicks  how long the Stand's own idle has been on, 1 or less when it is only starting now
     * @param tick       the Stand's tick count
     */
    public Shown next(Mode raw, boolean acting, double speedRatio, int idleTicks, int tick) {
        if (tick == lastTick) {
            return shown;
        }
        int dt = lastTick == NEVER || tick < lastTick ? 1 : Math.min(tick - lastTick, MAX_STEP);
        lastTick = tick;
        Mode now = mode(raw, tick);
        double speed = Math.abs(speedRatio);
        boolean walking = moving(speed, dt);
        // the ticks before a stop keep the way the walk ran
        if (speed >= MOVING_RATIO) {
            backwards = speedRatio < 0D;
        }
        if (acting) {
            clip = Clip.NONE;
            settleTarget = Float.NaN;
            velocity = 0F;
            return shown = Shown.NONE;
        }
        float rate = (float) Math.max(MIN_RATE, Math.min(MAX_RATE, speed)) * (backwards ? -1F : 1F);
        for (int pass = 0; pass < 4 && step(now, walking, rate, idleTicks, tick, pass == 0 ? dt : 0); pass++) {
            // a way in or out that ended, or a loop that settled, hands over to the next clip on the same tick
        }
        if (clip.loop) {
            return shown = new Shown(clip, loopTime, velocity, 0);
        }
        return shown = clip == Clip.NONE ? Shown.NONE
                : new Shown(clip, tick - start, 1F, clip == Clip.WALK_OUT ? outPhase : 0);
    }

    private Mode mode(Mode raw, int tick) {
        if (raw == Mode.AIR && mode == Mode.GROUND) {
            if (airSince == NEVER) {
                airSince = tick;
            }
            if (tick - airSince < AIR_GRACE) {
                return mode;
            }
        }
        airSince = NEVER;
        return mode = raw;
    }

    private boolean moving(double speedRatio, int dt) {
        if (speedRatio >= MOVING_RATIO) {
            stillTicks = 0;
            moving = true;
        }
        else if (moving && (stillTicks += dt) >= STILL_TICKS) {
            moving = false;
        }
        return moving;
    }

    /** One step of the clip on hand; true when it handed over to another clip. */
    private boolean step(Mode now, boolean walking, float rate, int idleTicks, int tick, int dt) {
        switch (clip) {
            case NONE -> {
                Clip in = wayIn(now, walking);
                if (in == Clip.NONE || idleTicks <= 1) {
                    return begin(in, tick);
                }
                clip = Clip.IDLE;
                loopTime = idleTicks % Clip.IDLE.ticks;
                velocity = 0F;
                settleTarget = Float.NaN;
                return true;
            }
            case IDLE -> {
                return loop(false, 0F, IDLE_KEYS, IDLE_SETTLE, wayIn(now, walking), tick, dt);
            }
            case WALK -> {
                return loop(now == Mode.GROUND && walking, rate, WALK_KEYS, WALK_SETTLE, Clip.WALK_OUT, tick, dt);
            }
            case HOVER -> {
                return loop(now == Mode.AIR, 1F, HOVER_KEYS, HOVER_SETTLE,
                        now == Mode.RETURN ? Clip.RETURN_IN_HOVER : Clip.HOVER_OUT, tick, dt);
            }
            case RETURN -> {
                return loop(now == Mode.RETURN, 1F, RETURN_KEYS, RETURN_SETTLE, Clip.RETURN_OUT, tick, dt);
            }
            default -> {
                if (tick - start < clip.ticks) {
                    return false;
                }
                Clip next = switch (clip) {
                    case WALK_IN -> Clip.WALK;
                    case HOVER_IN -> Clip.HOVER;
                    case RETURN_IN, RETURN_IN_HOVER -> Clip.RETURN;
                    default -> Clip.NONE;
                };
                clip = next;
                start = tick;
                loopTime = 0F;
                velocity = 0F;
                settleTarget = Float.NaN;
                return true;
            }
        }
    }

    private static Clip wayIn(Mode now, boolean walking) {
        return switch (now) {
            case AIR -> Clip.HOVER_IN;
            case RETURN -> Clip.RETURN_IN;
            case GROUND -> walking ? Clip.WALK_IN : Clip.NONE;
            case NONE -> Clip.NONE;
        };
    }

    private boolean begin(Clip next, int tick) {
        clip = next;
        start = tick;
        return next != Clip.NONE;
    }

    private boolean loop(boolean stay, float rate, float keys, float settle, Clip out, int tick, int dt) {
        if (Float.isNaN(settleTarget)) {
            loopTime += velocity * dt;
        }
        else {
            float left = settleTarget - loopTime;
            float move = Math.abs(velocity) * dt;
            loopTime = Math.abs(left) <= move ? settleTarget : loopTime + Math.signum(left) * move;
        }
        if (stay) {
            settleTarget = Float.NaN;
            loopTime %= clip.ticks;
            if (loopTime < 0F) {
                loopTime += clip.ticks;
            }
            velocity = rate;
            return false;
        }
        if (Float.isNaN(settleTarget)) {
            settleTarget = Math.round(loopTime / keys) * keys;
        }
        float left = settleTarget - loopTime;
        if (Math.abs(left) > 1e-4F) {
            velocity = Math.max(-settle, Math.min(settle, left));
            return false;
        }
        if (out == Clip.WALK_OUT) {
            outPhase = Math.floorMod(Math.round(settleTarget), Clip.WALK.ticks);
        }
        settleTarget = Float.NaN;
        velocity = 0F;
        return begin(out, tick);
    }
}
