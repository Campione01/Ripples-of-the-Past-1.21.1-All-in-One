package rotp.addons.twoh.client.overwrite.fx;

import rotp.addons.twoh.client.canonfx.bend.PetalShow;
import rotp.addons.twoh.net.AnnihilationPayload;

/**
 * The three annihilations by the payload's kind, pure. A kill keeps the corpse (vanilla's death fall, then the body
 * where it lies) for its hold, then takes it away. An erase takes the living body away at once and is no death. An
 * execution takes the living body away at once while the server runs the native death, and its soul flies to the
 * user when the body is gone. How a body goes is PetalShow's. Ages are ticks from where it begins to.
 */
final class AnnihilationTimeline {
    /** The body is gone (its copy's last frame is just before). */
    static final int VANISH = PetalShow.VANISH_TICKS;
    /** A kill whose body is still alive when its hold ends waits this long for the death before it is dropped. */
    static final int GRACE = 20;

    private AnnihilationTimeline() {}

    /** Ticks from the payload until the body begins to go: a kill's hold, nothing for an erase or an execution. */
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

    /** The copy is there until the body is gone (before it begins to go too: a kill's corpse). */
    static boolean drawn(double age) {
        return age < VANISH;
    }
}
