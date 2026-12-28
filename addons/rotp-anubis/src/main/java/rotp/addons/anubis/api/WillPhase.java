package rotp.addons.anubis.api;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** How the will of a drawn sword stands to its holder now. */
public enum WillPhase {
    /** It only whispers, and lends a hand. */
    WHISPER,
    /** It bends the holder's steps and eyes a little toward whom it wants. */
    PULL,
    /** It walks and strikes with the holder's body: a player's for a few seconds at most, a mob's as long as that holds it. */
    FIT,
    /** After a fit: it can start nothing for a while. */
    REST,
    /** Tamed: it does as it is told. */
    OBEYING;

    public static final StreamCodec<ByteBuf, WillPhase> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(WillPhase::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), WillPhase::ordinal);
}
