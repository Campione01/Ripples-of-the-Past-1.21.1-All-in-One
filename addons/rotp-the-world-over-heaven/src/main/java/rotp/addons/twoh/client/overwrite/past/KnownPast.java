package rotp.addons.twoh.client.overwrite.past;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.PastPayloads;

/**
 * The past of the target somebody looks at, of one at a time: asked for at the first look, again after every answer to a
 * write, and every {@link #AGAIN_MS} for what happens meanwhile. Client thread.
 */
public final class KnownPast {
    static final long AGAIN_MS = 2000;
    /** The server leaves out what is asked too often within a second. */
    private static final long UNANSWERED_MS = 500;

    /** Sends one question, if the server has a channel for it. */
    public interface Wire {
        void ask(SessionNonce nonce, int requestId, TargetKind kind, int row, boolean whole);
    }

    private record Asked(SessionNonce nonce, TargetKind kind, int row, boolean whole) {
        /** Whether what was told to that question does for this one: the same target, in the same session or in the one that renews it. */
        boolean goesOnFrom(@Nullable Asked before) {
            return before != null && kind == before.kind && row == before.row && (before.whole || !whole)
                    && (nonce.equals(before.nonce) || OwState.renewalOf(nonce, before.nonce));
        }
    }

    private static Wire wire = (nonce, requestId, kind, row, whole) -> {};
    private static int lastId;
    @Nullable
    private static Asked askedFor;
    private static long askedAtMs;
    private static long askedReceipt;
    /** The last question that was asked because something could have changed, not just because time went by. */
    private static int neededId;
    @Nullable
    private static ToldPast held;
    @Nullable
    private static Asked heldFor;
    private static int heldId;

    private KnownPast() {}

    public static void install(Wire w) {
        wire = w;
    }

    /**
     * What the server has told of this target, null as long as it has told nothing; asks when it is due.
     *
     * @param whole all of its past; otherwise the lines that are told where there is room for a few do
     * @param lastReceipt the number of the newest answer to a write
     */
    @Nullable
    public static ToldPast of(SessionNonce nonce, TargetKind kind, int row, boolean whole, long lastReceipt, long nowMs) {
        Asked target = new Asked(nonce, kind, row, whole);
        boolean isNeeded = !target.equals(askedFor) || lastReceipt != askedReceipt;
        boolean isAnswered = held != null && held.current() && target.equals(heldFor);
        if (isNeeded || nowMs - askedAtMs >= (isAnswered ? AGAIN_MS : UNANSWERED_MS)) {
            askedFor = target;
            askedReceipt = lastReceipt;
            askedAtMs = nowMs;
            lastId++;
            if (isNeeded) {
                neededId = lastId;
                held = held == null ? null : held.outdated();
            }
            wire.ask(nonce, lastId, kind, row, whole);
        }
        return target.goesOnFrom(heldFor) ? held : null;
    }

    /** An answer: kept when it is about the target asked for now and no newer one came before it. */
    public static void accept(PastPayloads.Past told, UUID reader) {
        Asked target = new Asked(told.nonce(), OwCodes.parse(TargetKind.class, told.target().kind().name(), TargetKind.NONE),
                told.target().row(), told.whole());
        if (!target.equals(askedFor) || target.equals(heldFor) && told.requestId() < heldId) {
            return;
        }
        ToldPast past = ToldPast.of(told, reader);
        held = told.requestId() < neededId ? past.outdated() : past;
        heldFor = target;
        heldId = told.requestId();
    }

    public static void reset() {
        askedFor = null;
        held = null;
        heldFor = null;
        heldId = 0;
        neededId = 0;
    }
}
