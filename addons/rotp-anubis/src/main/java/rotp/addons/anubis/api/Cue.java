package rotp.addons.anubis.api;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** A moment everybody near should see or hear. What it looks and sounds like is the client's business alone. */
public enum Cue {
    DRAWN,
    SHEATHED,
    /** It will not leave its scabbard. */
    STUCK,
    /** Only steel has come out. */
    DULL,
    LENT,
    TAKEN_BACK,
    /** An attack has been written down. */
    LEARNT,
    WEAKENED,
    PARRIED,
    DODGED,
    /** A stroke went through something. */
    PASSED_THROUGH,
    /** It is about to take its holder: they and whoever stands near have a moment left. */
    FIT_COMING,
    FIT_BEGINS,
    FIT_ENDS,
    /** The holder has torn themself free. */
    STRUGGLED_FREE,
    TAMED,
    /** Its holder begins to let it go over into another sword. */
    MOVE_BEGINS,
    MOVE_BROKEN_OFF,
    /** It lives in another sword now, the one in their other hand. */
    MOVED_OVER,
    /** The jackal shows itself for a moment. */
    SPIRIT,
    /** A Stand has caught the blade between its palms. For a moment nobody moves; then it breaks or is torn out of the hand. */
    CAUGHT,
    /** The blade has snapped in this body's hand. */
    BROKEN,
    /** The broken blade is whole again, and all of the spirit is in it. */
    MENDED;

    public static final StreamCodec<ByteBuf, Cue> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(Cue::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Cue::ordinal);
}
