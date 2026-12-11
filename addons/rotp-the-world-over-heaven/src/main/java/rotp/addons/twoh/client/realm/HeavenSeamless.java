package rotp.addons.twoh.client.realm;

import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * One seamless realm transfer on the client (ADDENDUM-63, REALM-FX.md 12), from the server's Before to the reveal of
 * the new world. Pure: {@link HeavenSeamlessClient} feeds it the two payloads, the level it sees, whether the new world
 * is drawn yet and the clock ({@link System#nanoTime()}), and draws what {@link #phase()} and the clocks say.
 * <ul>
 * <li>HOLD: the old picture stays over the screen; the vanilla transition screen of this transfer is skipped.</li>
 * <li>REVEAL: once the destination level is ours, its near world drawn and lit, and Ready said complete.</li>
 * <li>RELEASE: a given-up transfer (Ready not complete, the 180-tick limit, another level) lets the picture go; the
 * glue opens the old transition screen instead when the new level is still loading ({@link #takeFallback()}).</li>
 * </ul>
 * A Ready of another transfer is ignored; a new Before takes over from the one in hand.
 */
public final class HeavenSeamless {
    public enum Phase { IDLE, HOLD, REVEAL, RELEASE }

    /** What the glue must do for a transfer just given up. */
    public enum Fallback { NONE, SCREEN, FADE }

    /** Why a transfer was given up, for the log line. */
    public enum Cause { NONE, NOT_COMPLETE, TIMEOUT, OTHER_LEVEL, FAILED }

    static final double TICK_NANOS = 5.0E7;
    /** The server's own limit; the client lets go at the same mark if no Ready came (a lost connection). */
    public static final int TIMEOUT_TICKS = 180;
    /** Frames the new world must stay ready before the reveal: one upload; under a pack, its history too. */
    public static final int SETTLE_FRAMES = 2;
    public static final int SETTLE_FRAMES_PACK = 6;
    public static final int RELEASE_TICKS = 5;
    /**
     * A frame longer than this is a hitch: the settle count starts again, so the reveal begins on a world that draws
     * smoothly (H1-D25: a far-view mod rebuilt its renderer on the render thread for 1 to 4 s after the change).
     */
    static final long SMOOTH_FRAME_NANOS = 100_000_000L;
    /**
     * Ready this long without the smooth settle frames (a machine that never draws under 100 ms, about 9 fps), the
     * reveal comes anyway, marked rough for the log: a slow machine is never left behind the picture. The wait
     * counts ready frame time, each frame at most WAIT_FRAME_CAP_NANOS, so one long freeze does not use it up.
     */
    public static final int SMOOTH_WAIT_TICKS = 60;
    static final long WAIT_FRAME_CAP_NANOS = 500_000_000L;
    /** The reveal advances at most one tick a frame: a hitch during it pauses the front instead of jumping it. */
    static final long REVEAL_STEP_NANOS = 50_000_000L;

    private Phase phase = Phase.IDLE;
    @Nullable private UUID id;
    private boolean entering;
    @Nullable private String destination;
    private long started;
    private long revealNanos;
    private long lastFrameAt;
    private long longestRevealStep;
    private long releaseStarted;
    private boolean moved;
    private boolean arrived;
    private boolean serverReady;
    private int settled;
    private boolean readyHeld;
    private long readyNanos;
    private boolean roughReveal;
    private Fallback fallback = Fallback.NONE;
    private Cause cause = Cause.NONE;

    /**
     * The server's Before. Returns true when the glue must take the picture to hold now (nothing was held); a Before
     * over a running transfer keeps the picture it has and takes the transfer over.
     */
    public boolean before(UUID transferId, boolean entering, String destination, long now) {
        boolean fresh = phase == Phase.IDLE || phase == Phase.RELEASE;
        this.id = Objects.requireNonNull(transferId);
        this.entering = entering;
        this.destination = Objects.requireNonNull(destination);
        phase = Phase.HOLD;
        started = now;
        moved = false;
        arrived = false;
        serverReady = false;
        settled = 0;
        readyHeld = false;
        roughReveal = false;
        fallback = Fallback.NONE;
        cause = Cause.NONE;
        return fresh;
    }

    /** No picture could be taken: the transfer goes the vanilla way. */
    public void drop() {
        reset();
    }

    /** The server's Ready: complete lets the reveal come; not complete gives the transfer up. Others are stale. */
    public void ready(UUID transferId, boolean complete, long now) {
        if (phase != Phase.HOLD || !transferId.equals(id)) {
            return;
        }
        if (complete) {
            serverReady = true;
        } else {
            giveUp(Cause.NOT_COMPLETE, now);
        }
    }

    /** Whether the transition screen being made now is this transfer's own, to be skipped. */
    public boolean skipsScreen(boolean incoming) {
        return phase == Phase.HOLD && !arrived && entering == incoming;
    }

    /** The client's level changed to {@code dimension}. */
    public void levelChanged(String dimension, long now) {
        switch (phase) {
            case HOLD -> {
                moved = true;
                if (!arrived && dimension.equals(destination)) {
                    arrived = true;
                } else {
                    giveUp(Cause.OTHER_LEVEL, now);
                }
            }
            // a later move without a Before is the vanilla way's own: the old picture means nothing there
            case REVEAL, RELEASE -> reset();
            case IDLE -> { }
        }
    }

    /** Once a frame: {@code worldReady} is the client's own test of the destination (level, near meshes, light). */
    public void frame(boolean worldReady, boolean shaderPack, long now) {
        long step = lastFrameAt == 0L ? 0L : Math.max(0L, now - lastFrameAt);
        lastFrameAt = now;
        switch (phase) {
            case HOLD -> {
                if (ticks(now - started) >= TIMEOUT_TICKS) {
                    giveUp(Cause.TIMEOUT, now);
                } else if (arrived && serverReady && worldReady) {
                    if (!readyHeld) {
                        readyHeld = true;
                        readyNanos = 0L;
                    } else {
                        readyNanos += Math.min(step, WAIT_FRAME_CAP_NANOS);
                    }
                    settled = step > SMOOTH_FRAME_NANOS ? 0 : settled + 1;
                    boolean smooth = settled >= (shaderPack ? SETTLE_FRAMES_PACK : SETTLE_FRAMES);
                    if (smooth || ticks(readyNanos) >= SMOOTH_WAIT_TICKS) {
                        phase = Phase.REVEAL;
                        roughReveal = !smooth;
                        revealNanos = 0L;
                        longestRevealStep = 0L;
                    }
                } else {
                    settled = 0;
                    readyHeld = false;
                }
            }
            case REVEAL -> {
                revealNanos += Math.min(step, REVEAL_STEP_NANOS);
                longestRevealStep = Math.max(longestRevealStep, step);
                if (HeavenSeamlessTimeline.revealDone(ticks(revealNanos))) reset();
            }
            case RELEASE -> {
                if (ticks(now - releaseStarted) >= RELEASE_TICKS) reset();
            }
            case IDLE -> { }
        }
    }

    /** Logout: nothing is kept. */
    public void disconnect() {
        reset();
    }

    /** The glue took the screen fallback: the screen covers the picture, which goes at once. */
    public void screenShown() {
        if (phase == Phase.RELEASE) reset();
    }

    private void giveUp(Cause why, long now) {
        cause = why;
        // a level that changed is loading with no screen of its own (it was skipped): give it the old one
        fallback = moved ? Fallback.SCREEN : Fallback.FADE;
        phase = Phase.RELEASE;
        releaseStarted = now;
    }

    /**
     * The picture could not be drawn: it goes at once; a level that already changed gets the old screen. The transfer's
     * id, direction and cause stay readable for the log.
     */
    public void fail(long now) {
        if (phase == Phase.IDLE) {
            return;
        }
        Fallback f = phase == Phase.HOLD && moved ? Fallback.SCREEN : Fallback.NONE;
        reset();
        cause = Cause.FAILED;
        fallback = f;
    }

    private void reset() {
        phase = Phase.IDLE;
        moved = false;
        arrived = false;
        serverReady = false;
        settled = 0;
        readyHeld = false;
        fallback = Fallback.NONE;
    }

    /** The fallback of a transfer given up since the last call, once. */
    public Fallback takeFallback() {
        Fallback f = fallback;
        fallback = Fallback.NONE;
        return f;
    }

    public Phase phase() {
        return phase;
    }

    /** The old picture is over the screen (HOLD, REVEAL or RELEASE). */
    public boolean showsPicture() {
        return phase != Phase.IDLE;
    }

    /** The new world is still behind the picture: the realm's own first-frame cues wait. */
    public boolean holds() {
        return phase == Phase.HOLD || phase == Phase.RELEASE;
    }

    public boolean entering() {
        return entering;
    }

    @Nullable
    public UUID id() {
        return id;
    }

    @Nullable
    public String destination() {
        return destination;
    }

    public boolean arrived() {
        return arrived;
    }

    public boolean serverReady() {
        return serverReady;
    }

    public Cause cause() {
        return cause;
    }

    public float holdTicks(long now) {
        return ticks(now - started);
    }

    public float revealTicks(long now) {
        // frame() has counted the frames so far; between two frames the front moves on by at most one step
        return phase == Phase.REVEAL
                ? ticks(revealNanos + Math.min(Math.max(0L, now - lastFrameAt), REVEAL_STEP_NANOS)) : 0.0F;
    }

    /** The longest frame of the last reveal, in milliseconds (the log's check for a freeze or a jump). */
    /** The last reveal came after SMOOTH_WAIT_TICKS of ready frames that never ran smoothly. */
    public boolean roughReveal() {
        return roughReveal;
    }

    public long longestRevealFrameMillis() {
        return longestRevealStep / 1_000_000L;
    }

    public float releaseTicks(long now) {
        return phase == Phase.RELEASE ? ticks(now - releaseStarted) : 0.0F;
    }

    static float ticks(long nanos) {
        return (float) (nanos / TICK_NANOS);
    }
}
