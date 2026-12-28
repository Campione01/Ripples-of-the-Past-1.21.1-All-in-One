package rotp.addons.sbrextras.cigarettes;

import java.util.Optional;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.powersystem.standpower.StandPower;

/** The original skill owns admission, aim and the cloud. Only its successful cast emits this trail. */
public final class SmokeOriginBridge {
    private static final ResourceLocation BNRWK = ResourceLocation.fromNamespaceAndPath("rotp_bnrwk", "bnrwk");
    private static final String SMOKE_BOMB = "bnrwk_smoke_bomb";

    private SmokeOriginBridge() {}

    public static Optional<Vec3> origin(Player player) {
        if (ExhaleState.remaining(player) == 0) {
            return Optional.empty();
        }
        StandPower power = StandPower.get(player);
        if (power == null || !power.hasPower() || !BNRWK.equals(power.getPowerType().getId())
                || !power.isAbilityUnlocked(SMOKE_BOMB)) {
            return Optional.empty();
        }
        return Optional.of(ExhaleState.mouth(player));
    }

    public static Optional<Trail> trail(Player player, Vec3 cloud) {
        return origin(player).map(start -> new Trail(start, cloud));
    }

    public static void onCast(Player player, Vec3 cloud) {
        trail(player, cloud).ifPresent(packet -> PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, packet));
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Trail.TYPE, Trail.CODEC,
                (trail, context) -> trail.draw(context.player().level()));
    }

    public record Trail(Vec3 start, Vec3 cloud) implements CustomPacketPayload {
        static final Type<Trail> TYPE = new Type<>(ExtrasAddon.id("exhale_trail"));
        public static final StreamCodec<FriendlyByteBuf, Trail> CODEC = StreamCodec.of((buf, trail) -> {
            buf.writeVec3(trail.start);
            buf.writeVec3(trail.cloud);
        }, buf -> new Trail(buf.readVec3(), buf.readVec3()));

        @Override
        public Type<Trail> type() {
            return TYPE;
        }

        private void draw(Level level) {
            int steps = Math.max(1, (int) Math.ceil(start.distanceTo(cloud) * 2));
            Vec3 drift = cloud.subtract(start).normalize().scale(0.07);
            var random = level.getRandom();
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                Vec3 point = start.lerp(cloud, t);
                if (i > 0 && i < steps) {
                    point = point.offsetRandom(random, (float) (0.15 + 0.35 * t));
                }
                level.addParticle(random.nextFloat() < t ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                        point.x, point.y, point.z, drift.x, drift.y + 0.02, drift.z);
            }
        }
    }
}
