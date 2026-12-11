package rotp.addons.twoh.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.TwohTrueDamage;
import rotp.core.customobjects.entity_projectile.KnifeEntity;

@Mixin(value = KnifeEntity.class, remap = false)
abstract class ArmamentKnifeMixin {
    @WrapOperation(method = "onHitEntity", at = @At(value = "INVOKE", target =
            "Lrotp/core/util/functions/DamageUtil;hurtThroughInvulTicks(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean twoh$knifeHit(Entity target, DamageSource source, float amount, Operation<Boolean> original) {
        DamageSource routed = TwohTrueDamage.forDirectAttack(target, source);
        return routed != null && original.call(target, routed, amount);
    }
}