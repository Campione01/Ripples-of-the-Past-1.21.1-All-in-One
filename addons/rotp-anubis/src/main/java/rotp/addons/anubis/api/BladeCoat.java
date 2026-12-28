package rotp.addons.anubis.api;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;

/**
 * What a power lays on the blade as long as it is in it. How it looks is the business of whoever paints the sword.
 *
 * @param level how much of the power there is now, 1 to {@link #MOST_LEVEL}. In few steps, for everybody near is told of each change
 */
public record BladeCoat(Kind kind, int level) {
    public static final int MOST_LEVEL = 3;

    public enum Kind {
        /** Vines that carry Hamon. */
        VINES,
        /** Hamon that has just gone through the blade, without vines. */
        HAMON,
        FROST,
        FLAME,
        /** Electricity. */
        ARCS,
        /** Hot steel without a flame. */
        HEAT,
        /** The virus that makes dinosaurs. */
        VIRUS,
        /** The sword itself is a dinosaur. */
        SCALES,
        /** Iron that a magnetic power holds. */
        FILINGS
    }

    private static final StreamCodec<ByteBuf, Kind> KIND_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(Kind::ordinal, Kind.values(), ByIdMap.OutOfBoundsStrategy.ZERO), Kind::ordinal);
    public static final StreamCodec<ByteBuf, BladeCoat> STREAM_CODEC = StreamCodec.composite(
            KIND_CODEC, BladeCoat::kind,
            ByteBufCodecs.VAR_INT, BladeCoat::level,
            BladeCoat::new);

    /** One of which there is no more or less. */
    public BladeCoat(Kind kind) {
        this(kind, MOST_LEVEL);
    }

    /** @param share of all the power there can be, 0 to 1 */
    public static BladeCoat of(Kind kind, float share) {
        return new BladeCoat(kind, Mth.clamp(Mth.ceil(share * MOST_LEVEL), 1, MOST_LEVEL));
    }
}
