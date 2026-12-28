package rotp.addons.anubis.api;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** Everything a holder can ask of the sword: the one list that the packets, the will's say and the moves share. */
public enum HolderAct {
    /** Out of the scabbard, into the holder's own hand; one without a scabbard only wakes. */
    DRAW,
    /** Away with it. Never refused: it is the way out for everybody the spirit has a hold on. */
    SHEATHE,
    /** Throw it away with the drop key. Asked by the server itself. */
    DROP,
    /** Take another hotbar slot while it is out. Asked by the server itself. */
    SWITCH_SLOT,
    SLASH,
    /** Fast slashes for as long as the button is down. */
    FLURRY,
    /** The blade held against blows for as long as the button is down. */
    GUARD,
    /** A slash that passes matter and whatever it does not mean. With any sword the spirit lives in. */
    PHASING,
    /** Out of the scabbard and forward in one stroke. */
    DRAW_SLASH,
    /** Give it to the holder's Stand, whether it is out or not. */
    LEND,
    /** Take it back from the holder's Stand. */
    TAKE_BACK,
    /** Let the spirit go over into the sword in the other hand, for as long as the button is down ({@link Moving}). */
    MOVE_OVER,
    INFUSE;

    public static final StreamCodec<ByteBuf, HolderAct> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(HolderAct::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), HolderAct::ordinal);

    /** Whether a client may ask for it with a packet. */
    public boolean sentByClient() {
        return this != DROP && this != SWITCH_SLOT;
    }

    /** Whether it lasts while its button is down, so that a release follows the press. */
    public boolean held() {
        return this == FLURRY || this == GUARD || this == MOVE_OVER;
    }

    /** Whether it belongs to the buttons of our own antique sword. Every other sword keeps its own strokes. */
    public boolean needsAntiqueSword() {
        return this == SLASH || this == FLURRY || this == GUARD || this == DRAW_SLASH;
    }
}
