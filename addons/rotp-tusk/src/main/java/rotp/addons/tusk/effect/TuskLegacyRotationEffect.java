package rotp.addons.tusk.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

public final class TuskLegacyRotationEffect extends MobEffect {
    public TuskLegacyRotationEffect() {
        super(MobEffectCategory.HARMFUL, 0xFFC10A);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity target, int amplifier) {
        return false;
    }
}
