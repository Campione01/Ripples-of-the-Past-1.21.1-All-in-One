package rotp.addons.twoh.client.overwrite.timeflow;

/**
 * When the client asks the server where an area would land (rotp_twoh:time_flow_aim), apart from the game so its
 * rules can be checked on their own: a preview is asked when the client's own look moves to another chunk (or onto
 * nothing), at most every {@link #GAP_TICKS}, and again when an answer has not come in {@link #ANSWER_TICKS}; a write is
 * asked at once, since he clicked, and only once while it waits. Every request has a fresh id and only the answer to the
 * latest counts. The server raycasts anew each time: the client's look only says when to ask. Pure.
 */
public final class AimAsk {
    public static final int GAP_TICKS = 3;
    public static final int ANSWER_TICKS = 40;
    /** The key of a look that reaches no block. */
    public static final long MISS = Long.MIN_VALUE;

    private boolean asked;
    private long askedKey;
    private long askedAt;
    private boolean answered;
    /** The latest request is a write: nothing may make its answer stale until it comes or is lost. */
    private boolean writing;
    private int lastId = -1;
    private int nextId;

    /** The id of a preview to ask now for a look at chunk {@code key} (or {@link #MISS}), or -1. */
    public int preview(long key, long now) {
        boolean changed = !asked || key != askedKey;
        if (!changed && !lost(now) || writeWaits(now)) {
            return -1;
        }
        if (asked && now - askedAt < GAP_TICKS && now >= askedAt) {
            return -1;
        }
        return ask(key, now);
    }

    /** The id of a write, asked at once, or -1 while another waits for its answer. */
    public int write(long key, long now) {
        if (writeWaits(now)) {
            return -1;
        }
        int id = ask(key, now);
        writing = true;
        return id;
    }

    private boolean writeWaits(long now) {
        return writing && !answered && !lost(now);
    }

    private boolean lost(long now) {
        return asked && !answered && (now - askedAt >= ANSWER_TICKS || now < askedAt);
    }

    private int ask(long key, long now) {
        asked = true;
        askedKey = key;
        askedAt = now;
        answered = false;
        writing = false;
        lastId = nextId;
        nextId = nextId == Integer.MAX_VALUE ? 0 : nextId + 1;
        return lastId;
    }

    /** Whether an answer to request {@code id} is the one awaited. */
    public boolean answers(int id) {
        return asked && id == lastId;
    }

    public void answered() {
        answered = true;
    }

    public void reset() {
        asked = false;
        answered = false;
        writing = false;
        lastId = -1;
    }
}
