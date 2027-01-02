package rotp.addons.madeinheaven.state;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import rotp.core.api.control.LiquidWalkingProvider;
import rotp.core.powersystem.standpower.StandPower;

/**
 * 1.16 LiquidWalking: the sprint across water and lava from the phase of the buffs on (the manga's last fight is at
 * sea, where Pucci keeps up with the others in the water). Unlike 1.16 it goes on with the Stand put away, because the
 * acceleration itself outlives a retraction.
 */
public final class LiquidRun implements LiquidWalkingProvider {
    private static final float STAMINA_PER_TICK = 2.0F;
    private static final float LAVA_DAMAGE_PER_TICK = 1.0F;

    @Override
    public boolean carries(LivingEntity entity, FluidState fluid) {
        if (!entity.isSprinting() || entity.isShiftKeyDown()
                || TimeAccelerationService.phase(entity.level()) < TimeAccelerationService.BUFF_PHASE
                || !TimeLagService.sharesActiveAcceleration(entity)) {
            return false;
        }
        // The last positive fraction still supports a step.
        StandPower power = StandPower.get(entity);
        return power != null && power.getStamina() > 0.0F;
    }

    @Override
    public void onCarried(LivingEntity entity, FluidState fluid) {
        // taken on the bar's own tick, or a full bar flickers
        StandPower.get(entity).consumeStamina(STAMINA_PER_TICK, true);
        if (fluid.is(FluidTags.LAVA) && !entity.fireImmune()) {
            entity.hurt(entity.damageSources().hotFloor(), LAVA_DAMAGE_PER_TICK);
        }
    }
}
