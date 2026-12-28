package rotp.addons.anubis.api;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/** Which piece of its sword the spirit lives in. Only the antique sword breaks: two pieces then, with one will and one memory. */
public enum SwordPart implements StringRepresentable {
    WHOLE("whole"),
    /** The half with the grip: it can be wielded and lent like the whole sword. */
    HILT("hilt"),
    /** The broken-off half of the blade: it can be wielded and thrown, and no Stand can hold it. */
    POINT("point");

    public static final Codec<SwordPart> CODEC = StringRepresentable.fromEnum(SwordPart::values);
    public static final StreamCodec<ByteBuf, SwordPart> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(SwordPart::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), SwordPart::ordinal);

    private final String name;

    SwordPart(String name) {
        this.name = name;
    }

    /** Whether the spirit cannot live in both at the same time: twice in the same piece, or in the whole sword and a half of it. */
    public boolean excludes(SwordPart other) {
        return this == other || this == WHOLE || other == WHOLE;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
