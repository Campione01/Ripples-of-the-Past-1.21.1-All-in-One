package rotp.addons.d4c.client;

import rotp.addons.d4c.D4CAddon;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class D4CMummificationClient {
    private static final String STAGE = "rotp_d4c.client.mummification_stage";

    private D4CMummificationClient() {}

    /** The stage for this client entity, from 0 to 4. */
    public static int stage(Entity entity) {
        if (entity.getPersistentData().contains(STAGE)) {
            return entity.getPersistentData().getByte(STAGE);
        }
        if (entity instanceof LivingEntity living) {
            var effect = living.getEffect(D4CAddon.MUMMIFICATION);
            if (effect != null) {
                return Math.clamp(effect.getAmplifier() + 1, 0, 4);
            }
        }
        return 0;
    }

    public static void apply(Entity entity, int stage) {
        if (entity instanceof LivingEntity && stage >= 0 && stage <= 4) {
            entity.getPersistentData().putByte(STAGE, (byte) stage);
        }
    }
}
