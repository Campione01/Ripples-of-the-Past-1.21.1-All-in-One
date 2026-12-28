package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;

@Mixin(Entity.class)
abstract class MorphBurnMixin {
    @WrapOperation(method = "baseTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean twoh$burn(Entity burning, DamageSource fire, float amount, Operation<Boolean> original) {
        return burning instanceof ServerPlayer player ? MorphWeaknesses.whileBurning(player, () -> original.call(burning, fire, amount))
                : original.call(burning, fire, amount);
    }
}
