package rotp.addons.tusk.client;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.tusk.TuskAddon;

/** What the ACT wheel writes under a locked ACT: one line per unmet condition, Resolve first, and their style. */
public final class ActLockReasons {
    public static final int TITLE_COLOR = 0xA8A8A8;
    public static final int REASON_COLOR = 0xFF6060;
    public static final int REASON_GAP = 3;
    public static final int MAX_WIDTH = 220;

    private ActLockReasons() {}

    /** A lang key and its arguments. */
    public record Reason(String key, List<Object> args) {}

    /**
     * @param act 0 to 3; ACT n needs Resolve level n - 1, and its evolution step has its own key
     * @param spin whether Spin is installed; without it ACT 4's step asks for no lesson and no Steel Ball
     */
    public static List<Reason> of(int act, boolean meetsResolve, boolean gateLocked, boolean spin) {
        List<Reason> reasons = new ArrayList<>(2);
        if (!meetsResolve) {
            reasons.add(new Reason("gui.rotp_t.act_wheel.requires_resolve", List.of(act)));
        }
        if (gateLocked) {
            String step = "gui.rotp_t.act_wheel.requires_act" + (act + 1);
            reasons.add(new Reason(act == TuskAddon.ACT_4 && !spin ? step + "_no_spin" : step, List.of()));
        }
        return reasons;
    }

    public static int wrapWidth(int screenWidth) {
        return Math.max(1, Math.min(screenWidth - 16, MAX_WIDTH));
    }
}
