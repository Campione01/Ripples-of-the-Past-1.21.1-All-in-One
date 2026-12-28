package rotp.addons.anubis.mob;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;

/** What the body of a creature shows between its strokes, so that whoever fights it can see what comes. */
public enum Stance {
    /** The arm is up, and a stroke follows. */
    LIFTED,
    /** It has struck, and the blade hangs low: now it does not strike. */
    OPEN;

    static final StreamCodec<ByteBuf, Stance> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(Stance::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Stance::ordinal);
}
