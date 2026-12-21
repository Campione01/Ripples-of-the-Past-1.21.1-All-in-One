package rotp.core.mixin.damage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.damage.LimitBreakingHits;

// Apply first so a later source conversion wraps these actual dispatches.
@Mixin(value = Player.class, priority = 1100)
abstract class PlayerLimitMixin {
	@WrapOperation(method = "attack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
	private boolean jojo_ripples$direct(Entity contact, DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.hurt(contact, source, amount, () -> original.call(contact, source, amount));
	}

	@WrapOperation(method = "attack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
	private boolean jojo_ripples$sweep(LivingEntity target, DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.hurt(target, source, amount, () -> original.call(target, source, amount));
	}
}
