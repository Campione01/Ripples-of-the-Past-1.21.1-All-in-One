package rotp.addons.twoh.realm.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Unwired-audit C3: in the own realm the home field runs ability cooldowns {@code cooldownFactor} times as fast. The
 * core steps every cooldown by standCooldownRate (with the HUD resynced from the same clock); the time-rate channel it
 * reads would speed the actions up too, so the factor goes on the cooldown rate alone. With no time-rate provider the
 * core skips the rate, so the realm counts as one.
 */
@Mixin(value = StandPower.class, remap = false)
public abstract class RealmHomeCooldownMixin {
    @Inject(method = "standCooldownRate", at = @At("RETURN"), cancellable = true)
    private void twoh$realmCooldowns(CallbackInfoReturnable<Float> info) {
        LivingEntity user = ((StandPower) (Object) this).getUser();
        int factor = user == null ? 1 : RealmHomeField.cooldownFactor(user);
        if (factor > 1) info.setReturnValue(info.getReturnValueF() * factor);
    }

    @WrapOperation(method = "cooldownSteps",
            at = @At(value = "INVOKE", target = "Lrotp/core/api/time/EntityTimeRates;hasProviders()Z"))
    private boolean twoh$realmCountsAsARate(Operation<Boolean> original) {
        LivingEntity user = ((StandPower) (Object) this).getUser();
        return original.call() || user != null && RealmHomeField.cooldownFactor(user) > 1;
    }
}
