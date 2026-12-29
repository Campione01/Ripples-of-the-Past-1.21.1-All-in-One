package rotp.addons.twoh.overwrite;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.customobjects.DamageSourceModified;

final class LivingInfusion {
    /** Without the Corpse's heart, and for a dissolving kept from before its seconds were kept with it. */
    static final double DEFAULT_SECONDS = 20;
    private static final int TICKS_PER_SECOND = 20;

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
        // The seconds its writer's Corpse gave him when he wrote it.
        double seconds = record.effectValue() > 0 ? record.effectValue() : DEFAULT_SECONDS;
        float amount = (float) (target.getMaxHealth() / seconds);
        if (elapsed >= seconds * TICKS_PER_SECOND) {
            // Finish through ordinary death even if earlier pulses missed or floats left residual health.
            amount = Math.max(amount, target.getHealth());
        }
        float absorption = target.getAbsorptionAmount();
        target.setAbsorptionAmount(0);
        var pulse = new DamageSource(type, author);
        // Dissolving is no blow: without this each second threw the target 0.4 away from its writer, wherever they were.
        ((DamageSourceModified) pulse).jojo_ripples$modifyKnockback(0, 0);
        try {
            LivingOverwriteHandlers.damage(target, pulse, amount);
        }
        finally {
            if (target.isAlive() && target.getAbsorptionAmount() == 0 && absorption > 0) {
                target.setAbsorptionAmount(absorption);
            }
        }
    }
}
