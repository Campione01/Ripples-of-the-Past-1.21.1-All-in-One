package rotp.addons.twoh.client.overwrite;

import java.util.Objects;

import javax.annotation.Nullable;

/**
 * When the client asks the server for a position echo (rotp_twoh:position_echo), apart from the game so its rules can
 * be checked on their own: a selection is asked about once it has rested {@link #REST_TICKS}, with a fresh request id
 * each time; while it stays, it is asked again every {@link #RENEW_TICKS}, since the history sample Rewind Position
 * lands on moves on with time (never each frame), or later while the last request is unanswered (each unanswered wait
 * doubles up to {@link #MAX_WAIT_TICKS}); only the answer to the latest request counts, and a shown echo no
 * answer has renewed for {@link #KEEP_TICKS} goes (the server answers nothing to a request over its limit). A selection
 * is its source, the page session, the row and the written record. Pure.
 */
public final class EchoQuery {
    public static final int REST_TICKS = 3;
    public static final int RENEW_TICKS = 10;
    public static final int KEEP_TICKS = 30;
    /** The longest wait for an unanswered request before asking again. */
    public static final int MAX_WAIT_TICKS = 160;

    /** What the echo is of: nothing, the armed Rewind Position, or a page row's Rewind Position or Restore Truth. */
    public enum Source { NONE, ARMED, REWIND, RESTORE }

    private Source source = Source.NONE;
    @Nullable
    private Object session;
    private int kind;
    private int row = -1;
    private int record = -1;
    private long since;
    private boolean asked;
    private long askedAt;
    /** Ticks to wait for an answer before asking again: {@link #RENEW_TICKS}, doubled each time none came. */
    private int wait = RENEW_TICKS;
    private boolean pending;
    private int lastId = -1;
    private int nextId;
    private long answeredAt = Long.MIN_VALUE / 4;

    /**
     * The selection now; returns true when it differs from the last one (then whatever was shown for the last one is
     * no longer an answer). {@code kind} is the target kind's ordinal.
     */
    public boolean want(Source next, @Nullable Object nextSession, int nextKind, int nextRow, int nextRecord, long now) {
        if (next == source && Objects.equals(nextSession, session) && nextKind == kind && nextRow == row
                && nextRecord == record) {
            return false;
        }
        source = next;
        session = nextSession;
        kind = nextKind;
        row = nextRow;
        record = nextRecord;
        since = now;
        asked = false;
        lastId = -1;
        wait = RENEW_TICKS;
        pending = false;
        return true;
    }

    public Source source() {
        return source;
    }

    /** The request id to send now for the current selection, or -1 when nothing is due. */
    public int due(long now) {
        if (source == Source.NONE) {
            return -1;
        }
        boolean ask = asked ? now - askedAt >= (pending ? wait : RENEW_TICKS) || now < askedAt
                : now - since >= REST_TICKS || now < since;
        if (!ask) {
            return -1;
        }
        if (asked && pending) {
            // A link slower than the renewal answers each request after the next was sent: wait longer for this selection.
            wait = Math.min(wait * 2, MAX_WAIT_TICKS);
        }
        pending = true;
        asked = true;
        askedAt = now;
        lastId = nextId;
        nextId = nextId == Integer.MAX_VALUE ? 0 : nextId + 1;
        return lastId;
    }

    /** Whether an answer to request {@code id} is the one awaited for the current selection. */
    public boolean answers(int id) {
        return source != Source.NONE && asked && id == lastId;
    }

    public void answered(long now) {
        answeredAt = now;
        pending = false;
    }

    /** A shown echo that no answer has renewed for {@link #KEEP_TICKS}. */
    public boolean expired(long now) {
        return now - answeredAt > KEEP_TICKS || now < answeredAt;
    }

    public void reset() {
        want(Source.NONE, null, 0, -1, -1, 0);
        answeredAt = Long.MIN_VALUE / 4;
    }
}
