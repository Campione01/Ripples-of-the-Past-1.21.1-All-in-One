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
 * A quote is shown only while the draft still equals what it priced. Armed shows only after the server's reply says
 * armed. A new or lost nonce clears what was said with the server (revision, quote, arming); the draft itself stays for
 * the same world and player (coordinator, 2026-12-02: the server's session rolls, this is the client's fallback), is
 * marked as kept from the last page, and is priced again at once. Previews wait for the edits to rest and keep a gap
 * between them, since every page request shares the server's limit of 10 per second. A state whose fields or limits
 * changed (a field stopped, cast or paused, a part gained) drops the quote and prices the settings again at once, and a
 * refusal for want of room is asked again every 2 s, since a field ending elsewhere frees room with no state of his
 * (H1-D30).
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

    public enum Arm { NONE, ARMING, ARMED, REFUSED, UNANSWERED }

    /** One time_flow_edit as it went out. */
    public record Request(UUID nonce, int revision, boolean arm, TimeFlowSpec spec) {}

    /** The server's price for one spec: its result, souls and charge (already scaled by the server). */
    public record Quote(int revision, TimeFlowSpec request, Code code, long souls, int ritualTicks) {}

    private final TimeFlowDraft draft;
    @Nullable
    private UUID nonce;
    private int revision;
    @Nullable
    private Request sent;
    private boolean answered;
    private boolean uploading;
    private long sentAt = Long.MIN_VALUE / 4;
    private long editedAt = Long.MIN_VALUE / 4;
    @Nullable
    private Quote quote;
    private Arm arm = Arm.NONE;
    @Nullable
    private TimeFlowSpec armSpec;
    @Nullable
    private Code armCode;
    @Nullable
    private TimeFlowSpec serverArmed;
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
        nonce = null;
        carried = !draft.isDefault();
    }

    /** What was said with the server in the old session: the revision, the request out, the quote, the arming. */
    private void forgetTalk() {
        revision = 0;
        sent = null;
        answered = false;
        uploading = false;
        quote = null;
        arm = Arm.NONE;
        armSpec = null;
        armCode = null;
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
     * revision, quote or arming is kept, and the draft, kept as it was, is marked as carried over and priced at once.
     */
    public boolean accept(@Nullable UUID stateNonce, TwohTimeFlow.Limits limits, @Nullable TimeFlowSpec armed,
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
        serverArmed = armed;
        if (armed == null && arm == Arm.ARMED) {
            // cast, cleared or replaced: nothing of this editor waits any more
            arm = Arm.NONE;
        }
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
        quote = new Quote(reply.revision(), reply.request(), reply.code(), reply.souls(), reply.ritualTicks());
        if (last.arm()) {
            arm = reply.armed() ? Arm.ARMED : Arm.REFUSED;
            armSpec = last.spec();
            armCode = reply.code();
        }
        return true;
    }

    /** Session gone on the client's side (logging out): as if the server had ended it. */
    public void clear() {
        accept(null, TimeFlowDraft.NONE, null, null, List.of(), 0);
        serverArmed = null;
    }

    // ---------------------------------------------------------------------------------------------- edits
    /** The screen changed the draft: it is his now, no longer the last page's. */
    public void edited(long now) {
        editedAt = now;
        carried = false;
    }

    /** Whether a preview should go out now: new settings that rested, or a lost answer to the same ones. */
    public boolean wantsPreview(long now) {
        if (nonce == null || draft.problem() != null || arm == Arm.ARMING) {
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
        return send(false, now);
    }

    /** Arming the draft as it is; only while its fresh quote is OK (the server checks again anyway). */
    @Nullable
    public Request arm(long now) {
        if (!canArm()) {
            return null;
        }
        Request request = send(true, now);
        arm = Arm.ARMING;
        armSpec = request.spec();
        armCode = null;
        return request;
    }

    private Request send(boolean arming, long now) {
        Request request = new Request(Objects.requireNonNull(nonce), ++revision, arming, draft.spec());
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

    public boolean canArm() {
        Quote q = freshQuote();
        return nonce != null && draft.problem() == null && arm != Arm.ARMING && q != null && q.code() == Code.OK
                && !armedNow();
    }

    /** A request that got no answer: an arming then says so; a preview goes out again by itself. */
    public void tick(long now) {
        if (arm == Arm.ARMING && !uploading && !answered && now - sentAt >= ANSWER_TICKS) {
            arm = Arm.UNANSWERED;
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

    public Arm arm() {
        return arm;
    }

    /** The draft as it is now is what the server armed, by its reply. */
    public boolean armedNow() {
        return arm == Arm.ARMED && serverArmed != null && draft.spec().equals(armSpec);
    }

    /** The arming's refusal for the draft as it is, or null. */
    @Nullable
    public Code refusal() {
        return arm == Arm.REFUSED && draft.spec().equals(armSpec) ? armCode : null;
    }

    /** What the server holds armed (time_flow_state's armed): an earlier arming waiting to be cast. */
    @Nullable
    public TimeFlowSpec serverArmed() {
        return serverArmed;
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
