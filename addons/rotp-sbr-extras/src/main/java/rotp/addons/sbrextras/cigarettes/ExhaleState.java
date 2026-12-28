package rotp.addons.sbrextras.cigarettes;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** One server deadline also describes the current phase to a late tracker. Never saved or copied on death. */
public record ExhaleState(long until) {
    static final StreamCodec<ByteBuf, ExhaleState> CODEC =
            ByteBufCodecs.VAR_LONG.map(ExhaleState::new, ExhaleState::until);

    static void start(Player player, int ticks) {
        player.setData(CigarettesFeature.EXHALE, new ExhaleState(player.level().getGameTime() + ticks));
    }

    public static int remaining(Player player) {
        var state = player.getExistingDataOrNull(CigarettesFeature.EXHALE);
        return state == null ? 0 : (int) Math.max(0, state.until - player.level().getGameTime());
    }

    public static Vec3 mouth(Player player) {
        return player.getEyePosition().add(player.getLookAngle().scale(0.38)).add(player.getUpVector(1F).scale(-0.1));
    }

    static void tick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.hasData(CigarettesFeature.EXHALE)) {
            return;
        }
        int ticks = remaining(player);
        if (ticks == 0 || !player.isAlive()) {
            if (!player.level().isClientSide()) {
                player.removeData(CigarettesFeature.EXHALE);
            }
        } else if (player.level().isClientSide()) {
            // Short, world-lit puffs. Leave space between wisps as the breath runs out.
            Vec3 mouth = mouth(player);
            Vec3 look = player.getLookAngle();
            float density = Math.min(1F, ticks / 80F);
            var random = player.getRandom();
            if (ticks % 2 == 0 && random.nextFloat() < 0.35F + 0.65F * density) {
                Vec3 drift = look.scale(0.06 + 0.14 * density).offsetRandom(random, 0.04F);
                player.level().addParticle(ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z,
                        drift.x, drift.y + 0.015, drift.z);
                if (random.nextFloat() < density * 0.25F) {
                    player.level().addParticle(ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z,
                            drift.x * 0.65, drift.y * 0.65 + 0.025, drift.z * 0.65);
                }
            }
        }
    }
}
