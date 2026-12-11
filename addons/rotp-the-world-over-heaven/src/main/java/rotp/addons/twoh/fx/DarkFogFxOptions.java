package rotp.addons.twoh.fx;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** The dark fog (A4): sent every tick at the travelling field's centre, with the trap radius of that moment. */
public record DarkFogFxOptions(float radius) implements ParticleOptions {
    public static final float MAX_RADIUS = 16.0F;
    public static final MapCodec<DarkFogFxOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.FLOAT.fieldOf("radius").forGetter(DarkFogFxOptions::radius)).apply(i, DarkFogFxOptions::new));
    public static final StreamCodec<ByteBuf, DarkFogFxOptions> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.FLOAT, DarkFogFxOptions::radius, DarkFogFxOptions::new);

    public DarkFogFxOptions {
        radius = TwohFxParticles.clamp(radius, 0.5F, MAX_RADIUS);
    }

    @Override
    public ParticleType<DarkFogFxOptions> getType() {
        return TwohFxParticles.DARK_FOG;
    }
}
