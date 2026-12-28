package rotp.addons.twoh.client.overwrite.line;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/** What a press on a line did. {@code why} is the reason of a {@link Kind#REFUSED} one, null when there are no words for it. */
public record LinePress(Kind kind, @Nullable Component why) {
    public enum Kind {
        SENT,
        /** Goes out by itself once the price is known. */
        WAITING,
        /** The line is still busy with an earlier press; nothing was done. */
        BUSY,
        /** Cannot be written as it is set now; nothing was done. */
        REFUSED
    }

    public static final LinePress SENT = new LinePress(Kind.SENT, null);
    public static final LinePress WAITING = new LinePress(Kind.WAITING, null);
    public static final LinePress BUSY = new LinePress(Kind.BUSY, null);

    public LinePress {
        Objects.requireNonNull(kind);
    }

    public static LinePress refused(@Nullable Component why) {
        return new LinePress(Kind.REFUSED, why);
    }

    /** Whether something goes out because of it, now or when its price comes. */
    public boolean taken() {
        return kind == Kind.SENT || kind == Kind.WAITING;
    }

    /**
     * Why it was refused, when the offer it was made on says nothing against it: he is still speaking another write. Null
     * when there is nothing more to say.
     */
    @Nullable
    public Component untold(LineOffer offer) {
        return offer.reason() == null ? why : null;
    }
}
