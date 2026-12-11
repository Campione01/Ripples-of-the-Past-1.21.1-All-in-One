package rotp.addons.twoh.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.TwohTrueDamage;

@Mixin(Player.class)
abstract class ArmamentPlayerAttackMixin {
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean twoh$directHit(Entity target, DamageSource source, float amount, Operation<Boolean> original) {
        DamageSource routed = TwohTrueDamage.forDirectAttack(target, source);
        return routed != null && original.call(target, routed, amount);
    }

    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean twoh$sweepHit(LivingEntity target, DamageSource source, float amount, Operation<Boolean> original) {
        DamageSource routed = TwohTrueDamage.forDirectAttack(target, source);
        return routed != null && original.call(target, routed, amount);
    }
}