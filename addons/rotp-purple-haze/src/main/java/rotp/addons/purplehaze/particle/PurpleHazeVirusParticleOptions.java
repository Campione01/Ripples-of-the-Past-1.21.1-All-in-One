package rotp.addons.purplehaze.particle;

import java.util.UUID;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.addons.purplehaze.PurpleHazeAddon;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public record PurpleHazeVirusParticleOptions(
        int controllerId,
        UUID ownerUuid,
        boolean dragonBreath) implements ParticleOptions {
    public PurpleHazeVirusParticleOptions(int controllerId, UUID ownerUuid) {
        this(controllerId, ownerUuid, false);
    }

    public static final MapCodec<PurpleHazeVirusParticleOptions> CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    com.mojang.serialization.Codec.INT
                            .fieldOf("controller_id")
                            .forGetter(
                                    PurpleHazeVirusParticleOptions
                                            ::controllerId),
                    UUIDUtil.STRING_CODEC
                            .fieldOf("owner_uuid")
                            .forGetter(
                                    PurpleHazeVirusParticleOptions
                                            ::ownerUuid))
                    .apply(
                            instance,
                            PurpleHazeVirusParticleOptions::new));
    public static final StreamCodec<
            ByteBuf,
            PurpleHazeVirusParticleOptions> STREAM_CODEC =
                    StreamCodec.composite(
                            ByteBufCodecs.VAR_INT,
                            PurpleHazeVirusParticleOptions
                                    ::controllerId,
                            UUIDUtil.STREAM_CODEC,
                            PurpleHazeVirusParticleOptions
                                    ::ownerUuid,
                            PurpleHazeVirusParticleOptions::new);

    @Override
    public ParticleType<?> getType() {
        return dragonBreath ? PurpleHazeAddon.PURPLE_HAZE_BREATH.get()
                : PurpleHazeAddon.PURPLE_HAZE_VIRUS_PARTICLE.get();
    }

    PurpleHazeVirusParticleOptions asDragonBreath() {
        return new PurpleHazeVirusParticleOptions(controllerId, ownerUuid, true);
    }

    public void sendPair(ServerLevel level, double x, double y, double z) {
        level.sendParticles(this, x, y, z, 1, 0, 0, 0, 0);
        level.sendParticles(asDragonBreath(), x, y, z, 1, 0, 0, 0, 0);
    }

    /** The pair on a client, for an entity that ticks there too: as one particle of sendPair's packets lands. */
    public void addPair(Level level, double x, double y, double z) {
        level.addParticle(this, x, y, z, 0.0D, 0.0D, 0.0D);
        level.addParticle(asDragonBreath(), x, y, z, 0.0D, 0.0D, 0.0D);
    }
}
