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
 * One wave of wind pressure (A3), sent at the fist at the punch's hit frame, landed or not: the direction of the Stand's
 * look and the wave's reach. A zero direction reads as straight ahead along +Z.
 */
public record WindPressureFxOptions(float dx, float dy, float dz, float reach) implements ParticleOptions {
    public static final float MAX_REACH = 32.0F;
    public static final MapCodec<WindPressureFxOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.FLOAT.fieldOf("dx").forGetter(WindPressureFxOptions::dx),
            Codec.FLOAT.fieldOf("dy").forGetter(WindPressureFxOptions::dy),
            Codec.FLOAT.fieldOf("dz").forGetter(WindPressureFxOptions::dz),
            Codec.FLOAT.fieldOf("reach").forGetter(WindPressureFxOptions::reach)).apply(i, WindPressureFxOptions::new));
    public static final StreamCodec<ByteBuf, WindPressureFxOptions> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, WindPressureFxOptions::dx,
            ByteBufCodecs.FLOAT, WindPressureFxOptions::dy,
            ByteBufCodecs.FLOAT, WindPressureFxOptions::dz,
            ByteBufCodecs.FLOAT, WindPressureFxOptions::reach,
            WindPressureFxOptions::new);

    public WindPressureFxOptions {
        float x = Float.isFinite(dx) ? dx : 0.0F;
        float y = Float.isFinite(dy) ? dy : 0.0F;
        float z = Float.isFinite(dz) ? dz : 0.0F;
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len < 1.0E-4F) {
            x = 0.0F;
            y = 0.0F;
            z = 1.0F;
            len = 1.0F;
        }
        dx = x / len;
        dy = y / len;
        dz = z / len;
        reach = TwohFxParticles.clamp(reach, 0.5F, MAX_REACH);
    }

    @Override
    public ParticleType<WindPressureFxOptions> getType() {
        return TwohFxParticles.WIND_PRESSURE;
    }
}
