package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.impl.powers.vampirism.VampirismUtil;

@Mixin(VampirismUtil.class)
abstract class MorphIronGolemWeaknessMixin {
    @Inject(method = "hasIronGolemWeakness", at = @At("RETURN"), cancellable = true)
    private static void twoh$morphIronGolemWeakness(LivingEntity entity, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && MorphWeaknesses.ironGolemAggro(entity)) result.setReturnValue(true);
    }
}
