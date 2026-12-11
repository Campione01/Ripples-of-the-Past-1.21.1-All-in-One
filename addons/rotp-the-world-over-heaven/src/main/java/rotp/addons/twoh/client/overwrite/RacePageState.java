package rotp.addons.twoh.client.overwrite;

import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.client.overwrite.race.RaceFeedback;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads;

/** Latest server race details and charge state consumed by the overwrite page. */
public final class RacePageState {
    private static @Nullable RaceOverwritePayloads.Details details;
    private static @Nullable RaceOverwritePayloads.Status status;

    private RacePageState() {}

    public static void accept(RaceOverwritePayloads.Details payload) { details = payload; }
    /** The page reads the status; a write that did not happen is also said on the action bar while the page is closed. */
    public static void accept(RaceOverwritePayloads.Status payload) {
        status = payload;
        RaceFeedback.announce(RaceModel.Phase.valueOf(payload.phase().name()), RaceModel.Code.valueOf(payload.code().name()));
    }

    public static @Nullable RaceOverwritePayloads.Details details(SessionNonce nonce, TargetRef target) {
        return details != null && details.nonce().equals(nonce) && details.target().equals(target) ? details : null;
    }

    public static @Nullable RaceOverwritePayloads.Status status(SessionNonce nonce, TargetRef target) {
        return status != null && status.nonce().equals(nonce) && status.target().equals(target) ? status : null;
    }

    public static void reset() {
        details = null;
        status = null;
    }
}
