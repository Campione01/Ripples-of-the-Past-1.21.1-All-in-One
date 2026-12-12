package rotp.core.mixin.timeflow;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.api.control.PlayerFlightTransit;

@Mixin(value = Entity.class, priority = 1100)
public abstract class EntityFlightTransitMixin {
	@Inject(method = { "move", "push(DDD)V" }, at = @At("HEAD"), cancellable = true, require = 2)
	private void jojo_ripples$holdFlightAnchor(CallbackInfo ci) {
		if (PlayerFlightTransit.holdsBody((Entity) (Object) this)) {
			ci.cancel();
		}
	}

	@ModifyVariable(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
	private Vec3 jojo_ripples$holdFlightAnchorVelocity(Vec3 motion) {
		return PlayerFlightTransit.holdsBody((Entity) (Object) this) ? Vec3.ZERO : motion;
	}
}
