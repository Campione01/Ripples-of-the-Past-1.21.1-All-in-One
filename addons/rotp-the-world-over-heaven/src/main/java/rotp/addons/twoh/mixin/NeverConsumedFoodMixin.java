package rotp.addons.twoh.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.NeverConsumedUse;

@Mixin(LivingEntity.class)
abstract class NeverConsumedFoodMixin implements NeverConsumedUse.FoodEffects {
    @Unique private int rotpTwoh$foodCooldown;

    @Inject(method = "completeUsingItem", at = @At("HEAD"))
    private void rotpTwoh$resetFoodCooldown(CallbackInfo callback) {
        rotpTwoh$foodCooldown = NeverConsumedUse.MIN_COOLDOWN_TICKS;
    }

    @Redirect(method = "addEatEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
    private boolean rotpTwoh$foodCooldown(LivingEntity consumer, MobEffectInstance effect) {
        boolean applied = consumer.addEffect(effect);
        if (applied && consumer.isUsingItem() && NeverConsumedUse.canPreserve(consumer.getUseItem())) {
            rotpTwoh$foodCooldown = Math.max(rotpTwoh$foodCooldown, NeverConsumedUse.effectCooldown(effect));
        }
        return applied;
    }

    @Override
    public int twoh$foodCooldownTicks() {
        return Math.max(rotpTwoh$foodCooldown, NeverConsumedUse.MIN_COOLDOWN_TICKS);
    }
}
