package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.fate.AttackInstances;

import net.minecraft.world.level.Explosion;

/** While a blast hurts and pushes, it is one attack: its damage and its push on a subject are known as the same one. */
@Mixin(Explosion.class)
public abstract class ExplosionFateMixin {

	@Inject(method = "explode", at = @At("HEAD"))
	private void jojo_ripples$fateBlastBegins(CallbackInfo ci) {
		AttackInstances.enter(this);
	}

	@Inject(method = "explode", at = @At("RETURN"))
	private void jojo_ripples$fateBlastEnds(CallbackInfo ci) {
		AttackInstances.exit(this);
	}
}
