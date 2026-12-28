package rotp.addons.twoh.client.overwrite.line;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * What a way costs as it is set now, or why it cannot be written. Only {@link State#READY} can be: the source has already
 * compared the price with the souls.
 *
 * @param souls   the price in whole souls, 0 for free; {@link #NO_PRICE} when there is none to show
 * @param reason  why it cannot be written, in a few words; null when it can, is still being asked, or nobody knows
 * @param details what else to know of this very write, most important first, each a few words (how long, how many)
 */
public record LineOffer(State state, long souls, @Nullable Component reason, List<Component> details) {
    public static final long NO_PRICE = -1;

    public enum State {
        /** Something has to be picked first; the reason says what. */
        UNCHOSEN,
        /** The price is not known yet. A press now waits for it. */
        ASKING,
        READY,
        /** Priced, but he has not that many souls; the reason says it in words, for where no price is shown. */
        SHORT,
        /** It cannot be done to this target. */
        REFUSED,
        /** A part of the Saint's Corpse would open it. */
        LOCKED
    }

    public LineOffer {
        Objects.requireNonNull(state);
        details = List.copyOf(details);
    }

    public static LineOffer unchosen(Component what) {
        return new LineOffer(State.UNCHOSEN, NO_PRICE, what, List.of());
    }

    public static LineOffer asking() {
        return new LineOffer(State.ASKING, NO_PRICE, null, List.of());
    }

    public static LineOffer ready(long souls, List<Component> details) {
        return new LineOffer(State.READY, souls, null, details);
    }

    public static LineOffer tooDear(long souls, Component why, List<Component> details) {
        return new LineOffer(State.SHORT, souls, why, details);
    }

    /** At this price, which he can pay or not. */
    public static LineOffer at(long souls, boolean affordable) {
        return affordable ? ready(souls, List.of())
                : tooDear(souls, Component.translatable("message.rotp_twoh.quick.no_souls", souls), List.of());
    }

    public static LineOffer refused(@Nullable Component why) {
        return new LineOffer(State.REFUSED, NO_PRICE, why, List.of());
    }

    public static LineOffer locked(Component needs) {
        return new LineOffer(State.LOCKED, NO_PRICE, needs, List.of());
    }

    public boolean ready() {
        return state == State.READY;
    }

    /** Whether a price can be shown. */
    public boolean priced() {
        return souls >= 0;
    }
}
