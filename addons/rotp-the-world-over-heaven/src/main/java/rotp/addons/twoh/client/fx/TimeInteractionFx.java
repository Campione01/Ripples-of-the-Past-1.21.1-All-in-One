package rotp.addons.twoh.client.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import rotp.addons.twoh.net.OverwriteFxPayload;

/** Short, silent cues at the entity resolved by the server. */
public final class TimeInteractionFx {
    private TimeInteractionFx() {}

    public static void play(OverwriteFxPayload payload) {
        var particles = switch (payload.kind()) {
            case CONTACT_NEGATED -> ParticleTypes.WAX_OFF;
            case STOP_INTRUDED -> ParticleTypes.ELECTRIC_SPARK;
            case RECORDS_ZEROED -> ParticleTypes.HAPPY_VILLAGER;
            default -> null;
        };
        var level = Minecraft.getInstance().level;
        if (level == null || particles == null) {
            return;
        }
        for (var descriptor : payload.targets()) {
            var target = level.getEntity(descriptor.entityId());
            if (target == null) {
                continue;
            }
            double radius = Math.max(0.4, target.getBbWidth() * 0.55);
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4;
                double x = Math.cos(angle);
                double z = Math.sin(angle);
                level.addParticle(particles, target.getX() + radius * x, target.getY(0.55),
                        target.getZ() + radius * z, 0.03 * x, 0.01, 0.03 * z);
            }
        }
    }
}
