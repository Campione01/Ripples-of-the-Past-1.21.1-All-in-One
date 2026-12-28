package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Charge;
import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What the vanilla-way HUD keeps between frames beyond {@link OwState}: the states on this player already announced, and
 * the action-bar line last sent, so a line is sent again only when it changes or fades.
 */
public final class OwHudState {
    private static final Set<String> ANNOUNCED = new HashSet<>();
    private static boolean hasFirst;
    @Nullable
    private static String lastLine;
    private static long lastLineAt = Long.MIN_VALUE;
    /** Vanilla's action bar shows a line for 60 ticks; ours is sent again a little before it fades. */
    static final int RESEND_TICKS = 40;

    private OwHudState() {}

    static String key(StateOnMe s) {
        return s.opIndex() + "|" + s.label().getString() + "|" + s.author().getString();
    }

    /** The server sends them as he comes into the game, and after that only when they change: the first ones are no news. */
    static void received(List<StateOnMe> states) {
        if (hasFirst) {
            return;
        }
        hasFirst = true;
        states.forEach(state -> ANNOUNCED.add(key(state)));
    }

    /** The states on the player that were not there at the last look; the look is remembered. */
    static List<StateOnMe> newStatesOnMe(List<StateOnMe> now) {
        List<String> keys = now.stream().map(OwHudState::key).toList();
        List<String> added = HudPlacement.added(ANNOUNCED, keys);
        ANNOUNCED.clear();
        ANNOUNCED.addAll(keys);
        List<StateOnMe> out = new ArrayList<>();
        for (StateOnMe s : now) {
            if (added.contains(key(s))) {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * The first new state that someone else wrote on the player, to announce. One he wrote on himself is the result of
     * his own charge, whose action-bar line (a clamp at the limit, H1-D7) would be replaced a tick later otherwise.
     */
    @Nullable
    static StateOnMe byOthers(List<StateOnMe> added, String self) {
        for (StateOnMe s : added) {
            if (!s.author().getString().equals(self)) {
                return s;
            }
        }
        return null;
    }

    /**
     * The action-bar line during a charge of Over Heaven: how many and how much, in red when souls are short. None for a
     * single write: he has just ordered it, and saw its price.
     */
    @Nullable
    static Component chargeLine(Charge charge) {
        if (!charge.batch()) {
            return null;
        }
        String total = OwText.souls(charge.total());
        MutableComponent line = Component.translatable("hud.rotp_twoh.charge.over_heaven", charge.count(), total);
        if (!charge.affordable()) {
            line.append(" · ").append(Component.translatable(OwCodes.ResultCode.NO_SOULS.key(), total));
            return line.withStyle(ChatFormatting.RED);
        }
        return line;
    }

    /** Whether a line should go to the action bar now: when it changed, or when the last one is about to fade. */
    static boolean shouldSend(String line, long now) {
        if (line.equals(lastLine) && now >= lastLineAt && now - lastLineAt < RESEND_TICKS) {
            return false;
        }
        lastLine = line;
        lastLineAt = now;
        return true;
    }

    /** What the last line told of is over: the next one goes out at once, even if it reads the same. */
    static void forgetLine() {
        lastLine = null;
    }

    public static void reset() {
        ANNOUNCED.clear();
        hasFirst = false;
        lastLine = null;
        lastLineAt = Long.MIN_VALUE;
    }
}
