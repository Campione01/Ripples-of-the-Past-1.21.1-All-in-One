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
 * A death while eroded (A6), sent at the victim's position: the eroder's entity id (the wisp flies to him) and whether a
 * Saint's Corpse part went with the soul (a gold glint follows).
 */
public record ErosionWispFxOptions(int eroderId, boolean corpse) implements ParticleOptions {
    public static final MapCodec<ErosionWispFxOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.fieldOf("eroder").forGetter(ErosionWispFxOptions::eroderId),
            Codec.BOOL.fieldOf("corpse").forGetter(ErosionWispFxOptions::corpse)).apply(i, ErosionWispFxOptions::new));
    public static final StreamCodec<ByteBuf, ErosionWispFxOptions> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ErosionWispFxOptions::eroderId,
            ByteBufCodecs.BOOL, ErosionWispFxOptions::corpse,
            ErosionWispFxOptions::new);

    @Override
    public ParticleType<ErosionWispFxOptions> getType() {
        return TwohFxParticles.EROSION_WISP;
    }
}
