package rotp.addons.tusk.client.spin;

import net.minecraft.world.entity.Entity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.time.TuskTimeStop;

/** The client clock of a Tusk thing slowed in another Stand's stopped time (0.8.0 TuskTimeStop.rate). */
public final class TuskSlowRate {
    private static final float STAND_RATE = 1.0F / 6.0F;
    private static final float FLIGHT_RATE = 1.0F / 4.0F;

    private TuskSlowRate() {}

    public static float of(Entity entity) {
        if (entity == null || !TuskTimeStop.slow(entity)) {
            return 1.0F;
        }
        return entity instanceof TuskEntity ? STAND_RATE : FLIGHT_RATE;
    }
}
