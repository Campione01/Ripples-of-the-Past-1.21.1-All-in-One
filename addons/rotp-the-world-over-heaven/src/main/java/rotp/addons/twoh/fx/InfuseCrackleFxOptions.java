package rotp.addons.twoh.fx;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** An infused target's pass (A7), sent at each 20-tick loss of health: the target's entity id. */
public record InfuseCrackleFxOptions(int targetId) implements ParticleOptions {
    public static final MapCodec<InfuseCrackleFxOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.fieldOf("target").forGetter(InfuseCrackleFxOptions::targetId)).apply(i, InfuseCrackleFxOptions::new));
    public static final StreamCodec<ByteBuf, InfuseCrackleFxOptions> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, InfuseCrackleFxOptions::targetId, InfuseCrackleFxOptions::new);

    @Override
    public ParticleType<InfuseCrackleFxOptions> getType() {
        return TwohFxParticles.INFUSE_CRACKLE;
    }
}
