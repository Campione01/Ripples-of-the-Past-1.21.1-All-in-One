package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.fate.AttackInstances;

import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.phys.HitResult;

/**
 * A thrown potion's splash names its thrower as the source of the effects it gives, and its lingering cloud is an
 * entity of its own: while it breaks, what it gives and the cloud it leaves are known as this one shot.
 */
@Mixin(ThrownPotion.class)
public abstract class ThrownPotionFateMixin {

	@Inject(method = "onHit", at = @At("HEAD"))
	private void jojo_ripples$fateShotBreaks(HitResult hit, CallbackInfo ci) {
		AttackInstances.enter(this);
	}

	@Inject(method = "onHit", at = @At("RETURN"))
	private void jojo_ripples$fateShotBroke(HitResult hit, CallbackInfo ci) {
		AttackInstances.exit(this);
	}
}
