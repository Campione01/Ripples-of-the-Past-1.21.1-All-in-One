package rotp.addons.twoh.client.overwrite.race;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Code;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Phase;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The action bar line of a race write that did not happen (UF4-DS-D01: a write the server refused when it was started or
 * released said nothing once the page was closed, since only the page read the status). The page says it itself while
 * it shows the race group, and keeps it there until the player's next choice; on any other tab or screen it is the
 * action bar's. The words are the page's own (RaceText.code, the same refusal as its lock band). A charge that ends in
 * the target's loss is a refusal too, and a charge that was interrupted says what any other charge says when it is
 * (OwFeedback's line for ResultCode.INTERRUPTED); a cancel the player caused says nothing.
 */
public final class RaceFeedback {
    private RaceFeedback() {}

    /** Whether a status says why a write did not happen: its end refused, or a charge cancelled by the loss of its target. Pure. */
    public static boolean refusal(Phase phase, Code code) {
        return phase == Phase.END && code != Code.OK || phase == Phase.CANCELLED && code == Code.TARGET_LOST;
    }

    /** The line for a status, or null when there is nothing to tell or the page is open to say it. Pure. */
    @Nullable
    public static Component line(Phase phase, Code code, boolean pageOpen) {
        if (pageOpen) {
            return null;
        }
        if (phase == Phase.INTERRUPTED) {
            return Component.translatable(ResultCode.INTERRUPTED.key());
        }
        return refusal(phase, code) ? RaceText.code(code) : null;
    }


    public static void announce(Phase phase, Code code) {
        Minecraft minecraft = Minecraft.getInstance();
        Component line = line(phase, code, minecraft.screen instanceof TruthPageScreen page && page.showsRace());
        if (line != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(line, true);
        }
    }
}
