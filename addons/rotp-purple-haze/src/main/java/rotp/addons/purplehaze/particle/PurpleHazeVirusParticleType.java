package rotp.addons.purplehaze.particle;

import com.mojang.serialization.MapCodec;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

public final class PurpleHazeVirusParticleType
        extends ParticleType<PurpleHazeVirusParticleOptions> {
    private final MapCodec<PurpleHazeVirusParticleOptions> codec;
    private final StreamCodec<ByteBuf, PurpleHazeVirusParticleOptions> streamCodec;

    public PurpleHazeVirusParticleType() {
        this(false);
    }

    public PurpleHazeVirusParticleType(boolean dragonBreath) {
        super(false);
        // The registered particle id distinguishes the two visuals. Both carry the same owner data.
        codec = dragonBreath ? PurpleHazeVirusParticleOptions.CODEC.xmap(
                PurpleHazeVirusParticleOptions::asDragonBreath, options -> options)
                : PurpleHazeVirusParticleOptions.CODEC;
        streamCodec = dragonBreath ? PurpleHazeVirusParticleOptions.STREAM_CODEC.map(
                PurpleHazeVirusParticleOptions::asDragonBreath, options -> options)
                : PurpleHazeVirusParticleOptions.STREAM_CODEC;
    }

    @Override
    public MapCodec<PurpleHazeVirusParticleOptions> codec() {
        return codec;
    }

    @Override
    public StreamCodec<
            ? super RegistryFriendlyByteBuf,
            PurpleHazeVirusParticleOptions> streamCodec() {
        return streamCodec;
    }
}
