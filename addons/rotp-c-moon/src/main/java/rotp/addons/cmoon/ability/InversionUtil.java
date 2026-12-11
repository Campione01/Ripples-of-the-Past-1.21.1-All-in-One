package rotp.addons.cmoon.ability;

import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import rotp.addons.cmoon.CMoonAddon;
import rotp.addons.cmoon.CMoonConfig;
import rotp.addons.cmoon.entity.CMoonStandEntity;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

public final class InversionUtil {
    public static final int STANDARD_DURATION = 75;
    public static final int SHIFT_DURATION_BONUS = 45;
    public static final int HEART_DURATION = 150;

    private InversionUtil() {}

    public static void applyStandard(
            LivingEntity target, CMoonStandEntity stand) {
        int duration = STANDARD_DURATION
                + (stand.isShiftActive()
                        ? SHIFT_DURATION_BONUS
                        : 0);
        StandStatusOrigins.apply(target, new MobEffectInstance(
                CMoonAddon.CM_INVERSION,
                duration,
                CMoonConfig.DEFAULT_INVERSION_DAMAGE.get(),
                false,
                false,
                true), stand);

        Holder<MobEffect> injury = switch (target.getRandom().nextInt(3)) {
            case 0 -> ModStatusEffects.MISSHAPEN_ARMS;
            case 1 -> ModStatusEffects.MISSHAPEN_LEGS;
            default -> ModStatusEffects.MISSHAPEN_FACE;
        };
        StandStatusOrigins.apply(target, new MobEffectInstance(
                injury, duration, 1, false, false, true), stand);
    }

    public static void applyHeart(LivingEntity target, StandEntity stand) {
        if (!target.hasEffect(CMoonAddon.CM_INVERSION)) {
            StandStatusOrigins.apply(target, new MobEffectInstance(
                    CMoonAddon.CM_INVERSION,
                    HEART_DURATION,
                    CMoonConfig
                            .DEFAULT_HEART_INVERSION_DAMAGE.get(),
                    false,
                    false,
                    true), stand);
        }
    }
}
