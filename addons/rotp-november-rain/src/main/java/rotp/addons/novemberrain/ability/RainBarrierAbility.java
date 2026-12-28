package rotp.addons.novemberrain.ability;

import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The remake's rain_barrier (RainBarrier, "Large Rain Shield"), the Shift variation of rain_shield: staminaCostTick(5),
 * holdType, resolveLevelToUnlock(1), standRecoveryTicks(20), RAIN_ANIM. The full curtain surrounds the Stand.
 */
public final class RainBarrierAbility extends NovemberRainStandAbility {
    public static final double SAFE_RADIUS = 3.0D;
    public static final float KNOCKBACK = 0.5F;
    public static final float STAMINA_COST_TICK = 5.0F;
    public static final int RESOLVE_LEVEL = 1;
    public static final int RECOVERY_TICKS = 20;

    public RainBarrierAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .staminaCostTick(STAMINA_COST_TICK)
                .holdType()
                .resolveLevelToUnlock(RESOLVE_LEVEL)
                .standRecoveryTicks(RECOVERY_TICKS)
                .pose(RAIN_ANIM));
    }

    @Override
    protected void standTickPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (level.isClientSide()) {
            return;
        }
        RainCurtain.tick(stand, user, false);
    }
}
