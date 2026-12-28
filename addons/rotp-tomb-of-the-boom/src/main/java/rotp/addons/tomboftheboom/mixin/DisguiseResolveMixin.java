package rotp.addons.tomboftheboom.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tomboftheboom.Disguise;
import rotp.core.mechanics.resolve.ResolveCounter;

/** The donor adds 1.4 to totalMultiplier. This core applies records after the attack and health multiplier. */
@Mixin(value = ResolveCounter.class, remap = false)
public abstract class DisguiseResolveMixin {
    @Inject(method = "boostAddedValue", at = @At("HEAD"))
    private void tomb$captureBonus(float points, LivingEntity user, CallbackInfoReturnable<Float> callback,
            @Share("tombBonus") LocalFloatRef bonus) {
        bonus.set(points * Disguise.resolveBonus(user));
    }

    @ModifyArg(method = "boostAddedValue", index = 2, at = @At(value = "INVOKE",
            target = "Lrotp/core/mechanics/resolve/ResolveCounter;multiplyRecords(Lcom/google/common/collect/SortedMultiset;FF)F"))
    private float tomb$beforeRecords(float boosted, @Share("tombBonus") LocalFloatRef bonus) {
        return boosted + bonus.get();
    }

    @ModifyReturnValue(method = "getTotalBoostVisible", at = @At("RETURN"))
    private float tomb$shownMultiplier(float multiplier, LivingEntity user) {
        return multiplier + Disguise.resolveBonus(user);
    }
}
