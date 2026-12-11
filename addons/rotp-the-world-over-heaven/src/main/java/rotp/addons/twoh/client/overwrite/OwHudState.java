package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.StateOnMe;

import net.minecraft.network.chat.Component;

/**
 * What the vanilla-way HUD keeps between frames beyond {@link OwState}: the other users' time effects this player is
 * immune to (frontend brief 16.4, payload {@code time_immunity}, wave 4: its adapter fills this), the states on him
 * already announced, and the action-bar line last sent, so a line is sent again only when it changes or fades.
 */
public final class OwHudState {
    /** One of another user's time effects covering this player: its kind (a world-effect glyph name), owner, rate. */
    public record Immunity(String kind, Component owner, @Nullable String rate) {}

    private static final List<Immunity> IMMUNITIES = new ArrayList<>();
    private static final Set<String> ANNOUNCED = new HashSet<>();
    @Nullable
    private static String lastLine;
    private static long lastLineAt = Long.MIN_VALUE;
    /** Vanilla's action bar shows a line for 60 ticks; ours is sent again a little before it fades. */
    static final int RESEND_TICKS = 40;

    private OwHudState() {}

    public static List<Immunity> immunities() {
        return List.copyOf(IMMUNITIES);
    }

    /** The full set of time effects this player is immune to now. */
    public static void acceptImmunities(List<Immunity> now) {
        List<String> before = IMMUNITIES.stream().map(i -> i.kind() + "|" + i.owner().getString()).toList();
        IMMUNITIES.clear();
        IMMUNITIES.addAll(now);
        for (Immunity i : now) {
            if (!before.contains(i.kind() + "|" + i.owner().getString())) {
                OwHud.say(Component.translatable("hud.rotp_twoh.immune", i.owner()), false);
                break;
            }
        }
    }

    static String key(StateOnMe s) {
        return s.opIndex() + "|" + s.label().getString() + "|" + s.author().getString();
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

    /** Whether a line should go to the action bar now: when it changed, or when the last one is about to fade. */
    static boolean shouldSend(String line, long now) {
        if (line.equals(lastLine) && now >= lastLineAt && now - lastLineAt < RESEND_TICKS) {
            return false;
        }
        lastLine = line;
        lastLineAt = now;
        return true;
    }

    public static void reset() {
        IMMUNITIES.clear();
        ANNOUNCED.clear();
        lastLine = null;
        lastLineAt = Long.MIN_VALUE;
    }
}
