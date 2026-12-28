package rotp.addons.twoh.client.overwrite.race;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

/**
 * The latest race details and quote the server sent for the page's target, as the hooks adapter maps them. Each is
 * kept with the page session and the target row it answers, and read back only for that same session and row
 * (sessions told by value). A quote is shown only when every preview the page sent has been answered, so a price never
 * stands beside a choice newer than the one it was made for.
 */
public final class RaceStore {
    private record Key(SessionNonce nonce, TargetKind kind, int row) {
        boolean is(@Nullable SessionNonce n, TargetKind k, int r) {
            return OwModel.sameSession(nonce, n) && kind == k && row == r;
        }
    }

    @Nullable
    private static Key detailsKey;
    @Nullable
    private static RaceModel.Details details;
    @Nullable
    private static Key quoteKey;
    @Nullable
    private static RaceModel.Quote quote;
    private static int unanswered;
    private static long askedAt;
    /** The quote he pressed for last, and when (game time). */
    @Nullable
    private static RaceModel.Quote pressed;
    private static long pressedAt;

    private RaceStore() {}

    public static void acceptDetails(SessionNonce nonce, TargetKind kind, int row, RaceModel.Details data) {
        detailsKey = new Key(nonce, kind, row);
        details = data;
    }

    /** A status: a quote (or the arming that answers it) settles one preview; a charge step only updates. */
    public static void acceptQuote(SessionNonce nonce, TargetKind kind, int row, RaceModel.Quote status) {
        Key key = new Key(nonce, kind, row);
        if (quoteKey == null || !quoteKey.equals(key)) {
            unanswered = 0;
        }
        else if ((status.phase() == RaceModel.Phase.QUOTE || status.phase() == RaceModel.Phase.ARMED) && unanswered > 0) {
            unanswered--;
        }
        quoteKey = key;
        quote = status;
    }

    /** The page sent a preview for this target (game time): its answer is awaited, the old price no longer stands. */
    public static void previewSent(SessionNonce nonce, TargetKind kind, int row, long now) {
        Key key = new Key(nonce, kind, row);
        if (quoteKey == null || !quoteKey.equals(key) || lost(now)) {
            unanswered = 0;
        }
        quoteKey = key;
        quote = null;
        unanswered++;
        askedAt = now;
    }

    /** He presses for the change this quote prices. */
    public static void pressed(RaceModel.Quote shown, long now) {
        pressed = shown;
        pressedAt = now;
    }

    /** Whether the button beside this quote {@linkplain OwRequests#takesAgain takes a press} now; an answer brings a new one. */
    public static boolean takes(RaceModel.Quote shown, long now) {
        return shown.phase() == RaceModel.Phase.QUOTE
                && (pressed == null || OwRequests.takesAgain(pressedAt, shown != pressed, now));
    }

    /** Whether a preview has gone unanswered for so long that its price is not coming and has to be asked for again. */
    public static boolean lost(long now) {
        return unanswered > 0 && now - askedAt >= OwRequests.ANSWER_TICKS;
    }

    /** The target is within his reach now: an answer that it is too far away stands no longer, and counts as {@link #lost}. */
    public static void nearAgain(SessionNonce nonce, TargetKind kind, int row, long now) {
        var last = quote(nonce, kind, row);
        if (last == null || last.code() != RaceModel.Code.OUT_OF_REACH) return;
        quote = null;
        unanswered = 1;
        askedAt = now - OwRequests.ANSWER_TICKS;
    }

    @Nullable
    public static RaceModel.Details details(@Nullable SessionNonce nonce, TargetKind kind, int row) {
        return detailsKey != null && detailsKey.is(nonce, kind, row) ? details : null;
    }

    @Nullable
    public static RaceModel.Quote quote(@Nullable SessionNonce nonce, TargetKind kind, int row) {
        return quoteKey != null && quoteKey.is(nonce, kind, row) && unanswered == 0 ? quote : null;
    }

    public static void reset() {
        detailsKey = null;
        details = null;
        quoteKey = null;
        quote = null;
        unanswered = 0;
        pressed = null;
    }
}
