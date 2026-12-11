package rotp.addons.twoh.client.overwrite.race;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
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

    /** The page sent a preview for this target: its answer is awaited, the old price no longer stands. */
    public static void previewSent(SessionNonce nonce, TargetKind kind, int row) {
        Key key = new Key(nonce, kind, row);
        if (quoteKey == null || !quoteKey.equals(key)) {
            unanswered = 0;
        }
        quoteKey = key;
        quote = null;
        unanswered++;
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
    }
}
