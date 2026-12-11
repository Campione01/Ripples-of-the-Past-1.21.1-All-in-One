package rotp.addons.madeinheaven.client.cinematic;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * This client's copy of the critical crossing (ADDENDUM-62 B.3), from the server's snapshots (CriticalPointPayload):
 * which phase shows, how far into it, and the world coming back once the server has ended it. Plain state on a clock
 * the caller keeps (its own ticks, counted while a level runs), so a snapshot taken partway in (a login, a reconnect,
 * a change of dimension) carries on from the server's elapsed ticks, and nothing here depends on the level.
 *
 * <ul>
 * <li>A snapshot of another session drops whatever showed and starts that one; one of the same session moves the
 * phase on or corrects the clock when it is more than {@link #RESYNC_TICKS} off, so a resend changes nothing.</li>
 * <li>INACTIVE while a phase shows brings the world back from under the white (RETURN), which ends by itself;
 * INACTIVE otherwise, a repeated one included, leaves nothing.</li>
 * <li>A disconnect drops everything at once.</li>
 * </ul>
 */
public final class CriticalPointTracker {
    /** What shows: nothing, the cosmos, the white, or the world coming back from under the white. */
    public enum Stage {
        NONE,
        COSMIC,
        WHITE,
        RETURN
    }

    /** The server's phase ordinals (CriticalPointPayload.Phase). */
    public static final int INACTIVE = 0;
    public static final int COSMIC = 1;
    public static final int WHITE = 2;
    /** A local clock this many ticks off the server's is set back to it; nearer, it runs on smoothly. */
    public static final int RESYNC_TICKS = 2;
    /** A first snapshot later than this into COSMIC is a join partway: the cosmos comes up from white. */
    public static final int JOIN_SLACK_TICKS = 4;

    private Stage stage = Stage.NONE;
    @Nullable private UUID session;
    private int duration;
    private float base;
    private long anchor;
    private boolean joined;
    private long joinedAt;
    private float whiteFrom;
    private long endedAt;
    private float endWhite;
    private float readyAt = -1.0F;

    public Stage stage() {
        return stage;
    }

    @Nullable
    public UUID session() {
        return session;
    }

    public int duration() {
        return duration;
    }

    /** Whether the world is hidden: the cosmos or the white shows. */
    public boolean hidesWorld() {
        return stage == Stage.COSMIC || stage == Stage.WHITE;
    }

    /** Whether anything of the crossing shows. */
    public boolean active() {
        return stage != Stage.NONE;
    }

    public boolean coversLoadingScreen() {
        return stage == Stage.WHITE || stage == Stage.RETURN;
    }

    /** One snapshot from the server, taken at {@code clock}. */
    public void receive(@Nullable UUID snapshotSession, int phase, int elapsedTicks, int durationTicks, long clock) {
        if (phase != COSMIC && phase != WHITE) {
            if (hidesWorld()) {
                end(clock);
            }
            return;
        }
        if (snapshotSession == null) {
            clear();
            return;
        }
        Stage next = phase == COSMIC ? Stage.COSMIC : Stage.WHITE;
        int length = durationTicks > 0 ? durationTicks
                : next == Stage.COSMIC ? CriticalPointTimeline.COSMIC_TICKS : CriticalPointTimeline.WHITE_TICKS;
        int elapsed = Math.max(0, elapsedTicks);
        if (stage == Stage.NONE || !snapshotSession.equals(session)) {
            clear();
            session = snapshotSession;
            start(next, elapsed, length, clock);
            if (next == Stage.COSMIC && elapsed > JOIN_SLACK_TICKS) {
                joined = true;
                joinedAt = clock;
            }
            whiteFrom = 1.0F;
            return;
        }
        if (stage == next) {
            duration = length;
            float estimate = base + (clock - anchor);
            if (Math.abs(estimate - elapsed) > RESYNC_TICKS) {
                base = elapsed;
                anchor = clock;
            }
            return;
        }
        // the same crossing in another phase: on to WHITE, or back to one the server says still runs
        float whiteNow = white(clock, 0.0F);
        start(next, elapsed, length, clock);
        if (next == Stage.WHITE) {
            whiteFrom = whiteNow;
        }
        else {
            joined = true;
            joinedAt = clock;
        }
    }

    /** Each client tick, after the snapshots: the world's return runs on and ends by itself. */
    public void tick(long clock, boolean arrivalLoaded, boolean loadingScreen) {
        if (stage != Stage.RETURN) {
            return;
        }
        if (loadingScreen) {
            endedAt = clock;
            endWhite = 1.0F;
            readyAt = -1.0F;
            return;
        }
        float since = clock - endedAt;
        if (readyAt < 0.0F && arrivalLoaded) {
            readyAt = since;
        }
        if (CriticalPointTimeline.returned(since, CriticalPointTimeline.returnHold(readyAt))) {
            clear();
        }
    }

    public void disconnect() {
        clear();
    }

    /** Ticks into the phase showing, partial ticks included, at most its duration; 0 outside COSMIC and WHITE. */
    public float elapsed(long clock, float partial) {
        if (!hidesWorld()) {
            return 0.0F;
        }
        float elapsed = base + (clock - anchor) + partial;
        return Math.max(0.0F, Math.min(duration, elapsed));
    }

    /** The white over the view, 0 to 1. */
    public float white(long clock, float partial) {
        return switch (stage) {
            case COSMIC -> {
                float white = CriticalPointTimeline.cosmicWhite(elapsed(clock, partial), duration);
                yield joined ? Math.max(white, CriticalPointTimeline.joinWhite(clock - joinedAt + partial)) : white;
            }
            case WHITE -> CriticalPointTimeline.white(elapsed(clock, partial), whiteFrom);
            case RETURN -> {
                float since = clock - endedAt + partial;
                yield CriticalPointTimeline.returnWhite(since, CriticalPointTimeline.returnHold(readyAt), endWhite);
            }
            case NONE -> 0.0F;
        };
    }

    /** The light engulfing the cosmos, 0 to 1; whole in WHITE. */
    public float engulf(long clock, float partial) {
        return switch (stage) {
            case COSMIC -> CriticalPointTimeline.engulf(elapsed(clock, partial), duration);
            case WHITE -> 1.0F;
            default -> 0.0F;
        };
    }

    /** How far the cosmos has come up from under the crossing's flash, 0 to 1. */
    public float reveal(long clock, float partial) {
        return switch (stage) {
            case COSMIC -> CriticalPointTimeline.reveal(elapsed(clock, partial));
            case WHITE -> 1.0F;
            default -> 0.0F;
        };
    }

    /** COSMIC's clock for the sky: the phase's ticks, or all of COSMIC once WHITE has begun. */
    public float cosmicTicks(long clock, float partial) {
        return switch (stage) {
            case COSMIC -> elapsed(clock, partial);
            case WHITE -> CriticalPointTimeline.COSMIC_TICKS + elapsed(clock, partial);
            default -> 0.0F;
        };
    }

    private void start(Stage next, int elapsed, int length, long clock) {
        stage = next;
        duration = length;
        base = elapsed;
        anchor = clock;
    }

    private void end(long clock) {
        endWhite = white(clock, 0.0F);
        stage = Stage.RETURN;
        endedAt = clock;
        readyAt = -1.0F;
    }

    private void clear() {
        stage = Stage.NONE;
        session = null;
        duration = 0;
        base = 0.0F;
        anchor = 0L;
        joined = false;
        joinedAt = 0L;
        whiteFrom = 0.0F;
        endedAt = 0L;
        endWhite = 0.0F;
        readyAt = -1.0F;
    }

    @Override
    public String toString() {
        return "CriticalPointTracker[" + stage + ", " + Objects.toString(session) + ", " + duration + "]";
    }
}
