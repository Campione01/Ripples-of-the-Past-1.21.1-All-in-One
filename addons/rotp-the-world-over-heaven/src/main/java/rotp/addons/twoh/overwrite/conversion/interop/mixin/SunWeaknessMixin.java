package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.interop.MorphPowerInterop;
import rotp.core.impl.powers.vampirism.SunWeakness;

@Mixin(value = SunWeakness.class, remap = false)
abstract class SunWeaknessMixin {
    @ModifyExpressionValue(method = "tickSunBurn", at = @At(value = "INVOKE",
            target = "Lrotp/core/impl/powers/vampirism/SunWeakness;getSunDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;)F"))
    private static float twoh$useStoneFormInSunlight(float damage, LivingEntity entity) {
        return damage > 0.0F && MorphPowerInterop.petrifySunExposedMorph(entity) ? 0.0F : damage;
    }
}
