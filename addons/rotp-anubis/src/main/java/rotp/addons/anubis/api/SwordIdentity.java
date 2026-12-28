package rotp.addons.anubis.api;

import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Which home of which spirit a stack is. The ledger knows the newest version of each piece; a stack with an older one is a copy
 * or a leftover (SpiritLedger).
 */
public record SwordIdentity(UUID token, SwordPart part, int version) {
    public static final Codec<SwordIdentity> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("token").forGetter(SwordIdentity::token),
            SwordPart.CODEC.fieldOf("part").forGetter(SwordIdentity::part),
            Codec.INT.fieldOf("version").forGetter(SwordIdentity::version)
    ).apply(instance, SwordIdentity::new));
    public static final StreamCodec<ByteBuf, SwordIdentity> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SwordIdentity::token,
            SwordPart.STREAM_CODEC, SwordIdentity::part,
            ByteBufCodecs.VAR_INT, SwordIdentity::version,
            SwordIdentity::new);
}
