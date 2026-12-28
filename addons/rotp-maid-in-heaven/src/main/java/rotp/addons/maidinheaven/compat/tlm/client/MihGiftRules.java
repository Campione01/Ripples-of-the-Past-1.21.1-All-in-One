package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import rotp.core.client.ui.utils.HoverTipRules;

/**
 * When the owner is told how to give his Stand-less maid a job Stand: once as he comes within reach of her holding a disc
 * she may take, and on a job-Stand disc after the pointer has rested on it. Apart from drawing, so it can be checked
 * outside the game.
 */
public final class MihGiftRules {
    /** Ticks between looks for a maid in reach of a disc in hand. */
    public static final int LOOK_TICKS = 10;
    /** How near a maid must be to speak up, in blocks. */
    public static final double REACH = 6.0D;
    /** A tooltip not asked for within this long means the pointer has left the disc. */
    public static final long GAP_MILLIS = 150L;

    private MihGiftRules() {}

    /** The maids that entered the condition since the last look; {@code told} then holds exactly those still in it. */
    public static List<Integer> entered(Set<Integer> told, Set<Integer> inCondition) {
        told.retainAll(inCondition);
        List<Integer> fresh = new ArrayList<>();
        for (Integer id : inCondition) {
            if (told.add(id)) {
                fresh.add(id);
            }
        }
        return fresh;
    }

    /** A disc of a job Stand, with the owner's gift on. */
    public static boolean discHint(boolean giftOn, boolean jobStand) {
        return giftOn && jobStand;
    }

    /** The 1.5 s rest on one disc, counted from the tooltips asked for it. */
    public static final class DiscHover {
        private final HoverTipRules.Timer timer = new HoverTipRules.Timer();
        private long lastAsked = Long.MIN_VALUE;

        /** The tooltip of this stack is being built; whether the hint shows in it now. */
        public boolean shows(Object stack, long now) {
            lastAsked = now;
            return timer.step(stack, now);
        }

        /** Each tick: no tooltip for a moment means the count starts again. */
        public void idle(long now) {
            if (lastAsked != Long.MIN_VALUE && now - lastAsked > GAP_MILLIS) {
                timer.step(null, now);
                lastAsked = Long.MIN_VALUE;
            }
        }
    }
}
