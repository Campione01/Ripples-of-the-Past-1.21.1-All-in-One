package rotp.addons.twoh.client.overwrite.fx;

import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.net.AnnihilationPayload;

/**
 * The three annihilations by the payload's kind, pure. A kill keeps the corpse (vanilla's death fall, then the body
 * where it lies) for its hold, then twirls it away. An erase twirls the living body away at once and is no death. An
 * execution twirls the living body away at once while the server runs the native death, and its soul flies to the
 * user when the body is gone. Ages are ticks from the twirl's start.
 */
final class AnnihilationTimeline {
    /** The body is gone (its copy's last frame is just before). */
    static final int VANISH = (int) EraseTwirl.VANISH;
    /** A kill whose body is still alive when its hold ends waits this long for the death before it is dropped. */
    static final int GRACE = 20;

    private AnnihilationTimeline() {}

    /** Ticks between the payload and the twirl: a kill's hold, nothing for an erase or an execution. */
    static int hold(byte kind, int holdTicks) {
        return kind == AnnihilationPayload.KILL ? Math.max(0, holdTicks) : 0;
    }

    /** A killed body is copied where it lies; an erased or executed one in its living pose. */
    static boolean keepsPose(byte kind) {
        return kind == AnnihilationPayload.KILL;
    }

    /** An erased or executed original is hidden from the payload on; a killed one only once it is copied. */
    static boolean hiddenAtArrival(byte kind) {
        return kind != AnnihilationPayload.KILL;
    }

    /** An executed body's soul flies to the user (when this client knows him) as the body goes. */
    static boolean soul(byte kind, int killerId) {
        return kind == AnnihilationPayload.EXECUTION && killerId >= 0;
    }

    /** The copy's size at age t: whole before and early in the twirl, shrunk to nothing at the vanish. */
    static float scale(double age) {
        return age < 0 ? 1F : (float) EraseTwirl.collapseScale(age);
    }

    /** The copy is drawn until the body is gone (before the twirl too: a kill's corpse). */
    static boolean drawn(double age) {
        return age < VANISH;
    }
}
