package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.mechanics.JojoDefinitions;

@Mixin(SunWeakness.class)
abstract class MorphSunWeaknessMixin {
    @Inject(method = "hasSunWeakness", at = @At("RETURN"), cancellable = true)
    private static void twoh$exposeSpeciesSunWeakness(LivingEntity entity, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && MorphWeaknesses.has(entity, "sun_burn")) result.setReturnValue(true);
    }

    @WrapOperation(method = "entityTakesSunDamage", at = @At(value = "INVOKE",
            target = "Lrotp/core/impl/powers/vampirism/SunWeakness;hasSunWeakness(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private static boolean twoh$keepNativeSunDamage(LivingEntity entity, Operation<Boolean> original) {
        if (entity instanceof ServerPlayer && MorphWeaknesses.has(entity, "sun_burn")) {
            return JojoDefinitions.isUndeadOrVampiric(entity);
        }
        return original.call(entity);
    }
}
