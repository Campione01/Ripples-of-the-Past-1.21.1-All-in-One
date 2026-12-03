package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.vehicle.AbstractMinecart;

import rotp.core.client.timeflow.ClientVehicleTimeFlow;
import rotp.core.client.timeflow.TimeFlowLerpTarget;

/** A minecart on a client while a time-flow field moves it on the server: it follows the pose stream. */
@Mixin(AbstractMinecart.class)
public abstract class MinecartTimeFlowPlaybackMixin implements TimeFlowLerpTarget {
	@Shadow private int lerpSteps;
	@Shadow private double lerpX;
	@Shadow private double lerpY;
	@Shadow private double lerpZ;
	@Shadow private double lerpYRot;
	@Shadow private double lerpXRot;

	@Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$keepToPoseStream(double x, double y, double z, float yRot, float xRot, int steps,
			CallbackInfo ci) {
		AbstractMinecart cart = (AbstractMinecart) (Object) this;
		if (cart.level().isClientSide && ClientVehicleTimeFlow.playsBack(cart)) {
			ci.cancel();
		}
	}

	@Override
	public void jojo_ripples$lerpToward(double x, double y, double z, float yRot, float xRot, int steps) {
		lerpX = x;
		lerpY = y;
		lerpZ = z;
		lerpYRot = yRot;
		lerpXRot = xRot;
		lerpSteps = steps;
	}

	@Override
	public void jojo_ripples$stopLerp() {
		lerpSteps = 0;
	}
}
