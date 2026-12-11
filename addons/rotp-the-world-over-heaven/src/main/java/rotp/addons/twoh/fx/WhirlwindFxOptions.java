package rotp.addons.twoh.fx;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The whirlwind (A2), sent once at the cast point: its radius, the lead-in before it rises (the ring on the ground), and
 * how long it stands. Values outside the ranges are clamped on both sides.
 */
public record WhirlwindFxOptions(float radius, int leadTicks, int liveTicks, boolean mini) implements ParticleOptions {
    public static final float MAX_RADIUS = 8.0F;
    public static final int MAX_TICKS = 200;
    public static final MapCodec<WhirlwindFxOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.FLOAT.fieldOf("radius").forGetter(WhirlwindFxOptions::radius),
            Codec.INT.fieldOf("lead_ticks").forGetter(WhirlwindFxOptions::leadTicks),
            Codec.INT.fieldOf("live_ticks").forGetter(WhirlwindFxOptions::liveTicks),
            Codec.BOOL.optionalFieldOf("mini", false).forGetter(WhirlwindFxOptions::mini))
            .apply(i, WhirlwindFxOptions::new));
    public static final StreamCodec<ByteBuf, WhirlwindFxOptions> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, WhirlwindFxOptions::radius,
            ByteBufCodecs.VAR_INT, WhirlwindFxOptions::leadTicks,
            ByteBufCodecs.VAR_INT, WhirlwindFxOptions::liveTicks,
            ByteBufCodecs.BOOL, WhirlwindFxOptions::mini,
            WhirlwindFxOptions::new);

    public WhirlwindFxOptions(float radius, int leadTicks, int liveTicks) {
        this(radius, leadTicks, liveTicks, false);
    }

    public WhirlwindFxOptions {
        radius = TwohFxParticles.clamp(radius, 0.25F, MAX_RADIUS);
        leadTicks = TwohFxParticles.clamp(leadTicks, 0, MAX_TICKS);
        liveTicks = TwohFxParticles.clamp(liveTicks, 1, MAX_TICKS);
    }

    @Override
    public ParticleType<WhirlwindFxOptions> getType() {
        return TwohFxParticles.WHIRLWIND;
    }
}
