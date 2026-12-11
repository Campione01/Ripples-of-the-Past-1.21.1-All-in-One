package rotp.addons.cmoonreimagined.effect;

import rotp.core.customobjects.StatusEffectModified;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

public final class ArmsInversionEffect extends StatusEffectModified {
    public static final int COLOR = 0x9FD562;
    public static final float DAMAGE = 1.0F;

    public ArmsInversionEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(
            int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(
            LivingEntity entity, int amplifier) {
        if (entity.isAlive()
                && entity.level()
                        instanceof ServerLevel serverLevel) {
            if (entity.tickCount % 2 == 0) {
                serverLevel.sendParticles(
                        ParticleTypes.REVERSE_PORTAL,
                        entity.getX(),
                        entity.getY(),
                        entity.getZ(),
                        1,
                        0.0D,
                        0.0D,
                        0.0D,
                        4.0D);
            }
            if (damageTick(entity.tickCount, amplifier)) {
                // A plain hurt: the target's hurt cooldown turns the every-tick try into one hit per 10 ticks.
                entity.hurt(entity.damageSources().generic(), DAMAGE);
            }
        }
        return true;
    }

    // The original C-Moon's inversion gate: every tick at amplifier 0 and 1.
    public static boolean damageTick(int tickCount, int amplifier) {
        return tickCount % Math.max(1, amplifier) / 2 == 0;
    }
}
