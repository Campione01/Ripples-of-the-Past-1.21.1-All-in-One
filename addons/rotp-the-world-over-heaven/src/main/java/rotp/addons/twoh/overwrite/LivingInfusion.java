package rotp.addons.twoh.overwrite;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;

final class LivingInfusion {
    private static final int TICKS_PER_SECOND = 20;
    private static final int DISSOLVE_TICKS = 20 * TICKS_PER_SECOND;
    private static final float HEALTH_PER_PULSE = 0.05F;

    private LivingInfusion() {}

    static void tick(LivingEntity target, StateRecord record) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        long elapsed = OverwriteStates.gameTime(level) - record.createdGameTime();
        if (elapsed <= 0 || elapsed % TICKS_PER_SECOND != 0) {
            return;
        }
        var author = level.getServer().getPlayerList().getPlayer(record.author());
        var type = target.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(TwohSoulEnergy.OVERWRITE_DAMAGE);
        float amount = target.getMaxHealth() * HEALTH_PER_PULSE;
        if (elapsed >= DISSOLVE_TICKS) {
            // Finish through ordinary death even if earlier pulses missed or floats left residual health.
            amount = Math.max(amount, target.getHealth());
        }
        float absorption = target.getAbsorptionAmount();
        target.setAbsorptionAmount(0);
        try {
            LivingOverwriteHandlers.damage(target, new DamageSource(type, author), amount);
        }
        finally {
            if (target.isAlive() && target.getAbsorptionAmount() == 0 && absorption > 0) {
                target.setAbsorptionAmount(absorption);
            }
        }
    }
}
