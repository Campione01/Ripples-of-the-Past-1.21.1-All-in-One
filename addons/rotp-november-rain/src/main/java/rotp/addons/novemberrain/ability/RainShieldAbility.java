package rotp.addons.novemberrain.ability;

import rotp.addons.novemberrain.NovemberRainZones;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The remake's rain_shield (RainShield): holdType, staminaCostTick(2), cooldown(0), standRecoveryTicks(20), RAIN_ANIM.
 * The forward sector of the curtain follows the Stand even when its user stays behind.
 */
public final class RainShieldAbility extends NovemberRainStandAbility {
    public static final double RAIN_RADIUS = 2.0D;
    public static final double ARC_DEGREES = 120.0D;
    public static final float KNOCKBACK = 0.8F;
    public static final float STAMINA_COST_TICK = 2.0F;
    public static final int RECOVERY_TICKS = 20;
    public static final int PARTICLES_PER_TICK = 15;

    public RainShieldAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .holdType()
                .staminaCostTick(STAMINA_COST_TICK)
                .standRecoveryTicks(RECOVERY_TICKS)
                .pose(RAIN_ANIM));
    }

    public static boolean covers(StandEntity stand, Vec3 point) {
        return point.subtract(stand.position()).horizontalDistanceSqr() <= Mth.square(RAIN_RADIUS * NovemberRainZones.size(stand))
                && inArc(stand, point);
    }

    /** Use the Stand's yaw, including when it looks straight up or down. */
    public static boolean inArc(StandEntity stand, Vec3 point) {
        Vec3 offset = point.subtract(stand.position());
        double yaw = Math.toRadians(stand.getYRot());
        double forward = offset.z * Math.cos(yaw) - offset.x * Math.sin(yaw);
        return forward + 1.0E-8D >= offset.horizontalDistance() * Math.cos(Math.toRadians(ARC_DEGREES / 2.0D));
    }

    @Override
    protected void standTickPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (level.isClientSide()) {
            return;
        }
        RainCurtain.tick(stand, user, true);
    }
}
