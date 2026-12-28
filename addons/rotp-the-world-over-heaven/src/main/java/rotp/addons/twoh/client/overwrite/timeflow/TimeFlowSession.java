package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;

/**
 * The editor's side of the time-flow channel (timeflow\HANDOFF-CLIENT.md 2), pure so its rules can be
 * checked outside the game. Each request carries the page session's nonce and a revision that only rises; a reply is
 * taken only for the current nonce, the latest revision and the very spec that was sent, so a late answer never shows.
 * A quote is shown only while the draft still equals what it priced, and the draft may be written only while its quote
 * is OK and his souls cover it. A new or lost nonce clears what was said with the server (revision, quote, the write
 * asked for); the draft itself stays for the same world and player (coordinator, 2026-12-02: the server's session
 * rolls, this is the client's fallback), is marked as kept from the last page, and is priced again at once. Previews
 * wait for the edits to rest and keep a gap between them, since every page request shares the server's limit of 10 per
 * second. A state whose fields or limits changed (a field stopped, written or paused, a part gained) drops the quote and
 * prices the settings again at once, and a refusal for want of room is asked again every 2 s, since a field ending
 * elsewhere frees room with no state of his (H1-D30).
 */
public final class TimeFlowSession {
    /** Ticks an edit must rest before its preview goes out. */
    public static final int REST_TICKS = 4;
    /** Ticks between two requests at least. */
    public static final int GAP_TICKS = 6;
    /** Ticks after which an unanswered request counts as lost (the server drops a request over its limit). */
    public static final int ANSWER_TICKS = 40;
    /** Ticks between two asks while the quote refuses for want of room (fields that end elsewhere free it). */
    public static final int ROOM_TICKS = 40;
    /** Ticks a refused or unanswered write is told for: what was in its way may be gone by then. */
    public static final int TOLD_TICKS = 200;
    private static final long NEVER = Long.MIN_VALUE / 4;

    /** What became of the last press of Write or Aim. */
    public enum Asked { NONE, WAITING, REFUSED, UNANSWERED }

    /** One time_flow_edit as it went out; {@code shownSouls} is the price a write was pressed for, else -1. */
    public record Request(UUID nonce, int revision, TimeFlowPayloads.Purpose purpose, TimeFlowSpec spec, long shownSouls) {}

    /** The server's price for one spec: its result and its souls. */
    public record Quote(int revision, TimeFlowSpec request, Code code, long souls) {}

    private final TimeFlowDraft draft;
    @Nullable
    private UUID nonce;
    private int revision;
    @Nullable
    private Request sent;
    private boolean answered;
    private boolean uploading;
    /** The game time of the last request; the next world's may be lower, so it does not outlive its world. */
    private long sentAt = NEVER;
    private long editedAt = NEVER;
    @Nullable
    private Quote quote;
    private Asked asked = Asked.NONE;
    private long askedAt = NEVER;
    @Nullable
    private TimeFlowSpec askedSpec;
    @Nullable
    private Code askedCode;
    @Nullable
    private TimeFlowSpec aimed;
    private List<TwohTimeFlow.ActiveRow> fields = List.of();
    private final Map<UUID, Long> stopping = new HashMap<>();
    private int dropped;
    /** The world and player the draft belongs to, and the drafts kept for the others met in this game. */
    private String owner = "";
    private final Map<String, TimeFlowDraft.Snapshot> kept = new HashMap<>();
    /** The draft came over from the last page and he has not touched it since. */
    private boolean carried;
    /** His fields or limits changed since the quote: the settings are priced again with no edit of his. */
    private boolean recheck;

    public TimeFlowSession(TimeFlowDraft draft) {
        this.draft = draft;
    }

    /**
     * The world and player the next states belong to: another one puts this draft aside and brings back its own (or
     * the default), with nothing said with the server kept.
     */
    public void owner(String key) {
        if (key.equals(owner)) {
            return;
        }
        kept.put(owner, draft.snapshot());
        TimeFlowDraft.Snapshot back = kept.get(key);
        owner = key;
        if (back != null) {
            draft.restore(back);
        }
        else {
            draft.reset();
        }
        forgetTalk();
        sentAt = NEVER;
        nonce = null;
        carried = !draft.isDefault();
    }

    /** What was said with the server in the old session: the revision, the request out, the quote, the write asked for. */
    private void forgetTalk() {
        revision = 0;
        sent = null;
        answered = false;
        uploading = false;
        quote = null;
        asked = Asked.NONE;
        askedSpec = null;
        askedCode = null;
        stopping.clear();
        recheck = false;
    }

    /** The draft came over from the last page and he has not changed it since. */
    public boolean carried() {
        return carried;
    }

    public TimeFlowDraft draft() {
        return draft;
    }

    @Nullable
    public UUID nonce() {
        return nonce;
    }

    // ---------------------------------------------------------------------------------------------- from the server
    /**
     * A time_flow_state. Returns true when it began another session (or ended one): then nothing of the old session's
     * revision, quote or request is kept, and the draft, kept as it was, is marked as carried over and priced at once.
     */
    public boolean accept(@Nullable UUID stateNonce, TwohTimeFlow.Limits limits, @Nullable TimeFlowSpec aimedNow,
            @Nullable TimeFlowPayloads.Reply reply, List<TwohTimeFlow.ActiveRow> rows, long now) {
        boolean other = !Objects.equals(stateNonce, nonce);
        if (other) {
            nonce = stateNonce;
            forgetTalk();
            draft.applyLimits(limits);
            carried = carried || !draft.isDefault();
            editedAt = now - REST_TICKS;
        }
        else {
            TimeFlowSpec before = draft.spec();
            boolean moved = !fields.equals(rows) || !limits.equals(draft.limits());
            draft.applyLimits(limits);
            if (!before.equals(draft.spec())) {
                editedAt = now;
            }
            else if (moved && reply == null) {
                // what the server said priced the old room and limits: show none until it says it again
                quote = null;
                recheck = true;
            }
        }
        aimed = aimedNow;
        fields = List.copyOf(rows);
        stopping.keySet().removeIf(id -> fields.stream().noneMatch(row -> row.id().equals(id)));
        if (reply != null) {
            take(stateNonce, reply);
        }
        return other;
    }

    /** A reply, if it answers the latest request of this session; else it is dropped. */
    boolean take(@Nullable UUID stateNonce, TimeFlowPayloads.Reply reply) {
        Request last = sent;
        if (stateNonce == null || !stateNonce.equals(nonce) || last == null || reply.revision() != last.revision()
                || !reply.request().equals(last.spec())) {
            dropped++;
            return false;
        }
        answered = true;
        quote = new Quote(reply.revision(), reply.request(), reply.code(), reply.souls());
        if (last.purpose() != TimeFlowPayloads.Purpose.PREVIEW) {
            asked = reply.taken() ? Asked.NONE : Asked.REFUSED;
            askedSpec = last.spec();
            askedCode = reply.code();
        }
        return true;
    }

    /** Session gone on the client's side (logging out): as if the server had ended it. */
    public void clear() {
        accept(null, TimeFlowDraft.NONE, null, null, List.of(), 0);
        sentAt = NEVER;
    }

    // ---------------------------------------------------------------------------------------------- edits
    /** The screen changed the draft: it is his now, no longer the last page's. */
    public void edited(long now) {
        editedAt = now;
        carried = false;
    }

    /** Whether a preview should go out now: new settings that rested, or a lost answer to the same ones. */
    public boolean wantsPreview(long now) {
        if (nonce == null || draft.problem() != null || asked == Asked.WAITING) {
            return false;
        }
        if (now - sentAt < GAP_TICKS) {
            return false;
        }
        TimeFlowSpec spec = draft.spec();
        if (sent == null || !sent.spec().equals(spec)) {
            return now - editedAt >= REST_TICKS;
        }
        if (uploading) {
            return false;
        }
        if (recheck || answered && now - sentAt >= ROOM_TICKS && roomRefused()) {
            return true;
        }
        return !answered && now - sentAt >= ANSWER_TICKS;
    }

    /** The quote refuses for want of room (his count or the place's), which frees with no edit of his. */
    private boolean roomRefused() {
        Quote q = freshQuote();
        TimeFlowSpec spec = draft.spec();
        return q != null && TimeFlowText.codeKey(q.code(), spec.multiplier(), spec.radiusChunks(), spec.scope(),
                draft.limits()).endsWith(".no_room");
    }

    public Request preview(long now) {
        return send(TimeFlowPayloads.Purpose.PREVIEW, now, -1);
    }

    /** Writes the draft as it is, or has its place chosen first; null while it may not be (the server checks again). */
    @Nullable
    public Request ask(TimeFlowPayloads.Purpose purpose, long now, long souls) {
        Quote shown = freshQuote();
        if (!canWrite(souls) || shown == null) {
            return null;
        }
        Request request = send(purpose, now, purpose == TimeFlowPayloads.Purpose.WRITE ? shown.souls() : -1);
        asked = Asked.WAITING;
        askedAt = now;
        askedSpec = request.spec();
        askedCode = null;
        return request;
    }

    private Request send(TimeFlowPayloads.Purpose purpose, long now, long shownSouls) {
        Request request = new Request(Objects.requireNonNull(nonce), ++revision, purpose, draft.spec(), shownSouls);
        sent = request;
        answered = false;
        sentAt = now;
        recheck = false;
        return request;
    }

    void beginTransfer(Request request) {
        if (sent == request) uploading = true;
    }

    void endTransfer(Request request, long now) {
        if (sent == request) {
            uploading = false;
            sentAt = now;
        }
    }

    /** Whether the draft may be written now: the server's price for it is here, says OK, and {@code souls} cover it. */
    public boolean canWrite(long souls) {
        Quote q = freshQuote();
        return nonce != null && draft.problem() == null && asked != Asked.WAITING && q != null && q.code() == Code.OK
                && q.souls() <= souls;
    }

    /** A request that got no answer: a write then says so; a preview goes out again by itself. */
    public void tick(long now) {
        if (asked == Asked.WAITING) {
            if (!uploading && !answered && now - sentAt >= ANSWER_TICKS) {
                asked = Asked.UNANSWERED;
            }
        }
        else if (now - askedAt >= TOLD_TICKS) {
            asked = Asked.NONE;
        }
    }

    // ---------------------------------------------------------------------------------------------- what to show
    /** The quote of the draft as it is now; null while none answered these settings. */
    @Nullable
    public Quote freshQuote() {
        Quote q = quote;
        return q != null && q.request().equals(draft.spec()) ? q : null;
    }

    /** A request for these settings is out and not answered yet, or they wait to be sent. */
    public boolean updating() {
        if (nonce == null || draft.problem() != null) {
            return false;
        }
        return freshQuote() == null;
    }

    public Asked asked() {
        return asked;
    }

    public long askedAt() {
        return askedAt;
    }

    /** Why the draft as it is was not written, or null; OK when the settings were right and something else was in the way. */
    @Nullable
    public Code refusal() {
        return asked == Asked.REFUSED && draft.spec().equals(askedSpec) ? askedCode : null;
    }

    /** The area the server lets him choose the place of now, or null. */
    @Nullable
    public TimeFlowSpec aimed() {
        return aimed;
    }

    /** Whether the server took the area whose place he asked to choose. */
    boolean mayAim() {
        return asked == Asked.NONE && aimed != null && aimed.equals(askedSpec);
    }

    public List<TwohTimeFlow.ActiveRow> fields() {
        return fields;
    }

    // ---------------------------------------------------------------------------------------------- stopping
    /** Stops a field of his; the row says so until the server's list drops it, or until the answer is lost. */
    @Nullable
    public UUID stop(UUID field, long now) {
        if (nonce == null || fields.stream().noneMatch(row -> row.id().equals(field))) {
            return null;
        }
        stopping.put(field, now);
        return nonce;
    }

    public boolean stopping(UUID field, long now) {
        Long at = stopping.get(field);
        return at != null && now - at < ANSWER_TICKS;
    }

    // ---------------------------------------------------------------------------------------------- for the checks
    int revision() {
        return revision;
    }

    int dropped() {
        return dropped;
    }
}
