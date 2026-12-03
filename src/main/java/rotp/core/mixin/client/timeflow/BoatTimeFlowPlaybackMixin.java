package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;

import rotp.core.client.timeflow.ClientVehicleTimeFlow;
import rotp.core.client.timeflow.TimeFlowLerpTarget;
import rotp.core.subsystems.time.TimeFlowPlayback;

/**
 * A boat on a client while a time-flow field moves it on the server: it follows the pose stream, and when this
 * client's player drives it, it leaves its motion to the server and turns its rider with the yaw it is shown at.
 * Handed back, it first covers what the playback had left, then moves itself again.
 */
@Mixin(Boat.class)
public abstract class BoatTimeFlowPlaybackMixin implements TimeFlowLerpTarget {
	@Shadow private float deltaRotation;
	@Shadow private int lerpSteps;
	@Shadow private double lerpX;
	@Shadow private double lerpY;
	@Shadow private double lerpZ;
	@Shadow private double lerpYRot;
	@Shadow private double lerpXRot;
	@Unique private boolean jojo_ripples$handingBack;
	@Unique private boolean jojo_ripples$glidingOn;

	// Asked by the boat's motion and by its packet interpolation.
	@WrapOperation(method = { "tick", "tickLerp" }, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/Boat;isControlledByLocalInstance()Z"), require = 2)
	private boolean jojo_ripples$leaveFieldMotionToServer(Boat boat, Operation<Boolean> original) {
		return !ClientVehicleTimeFlow.isServerDriven(boat) && original.call(boat);
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/Boat;tickLerp()V"), require = 1)
	private void jojo_ripples$followPoseStream(Boat boat, Operation<Void> original) {
		if (!boat.level().isClientSide) {
			original.call(boat);
			return;
		}
		TimeFlowPlayback.Handoff handoff = ClientVehicleTimeFlow.pendingHandoff(boat);
		if (handoff == null) {
			jojo_ripples$handingBack = false;
		}
		else {
			if (!jojo_ripples$handingBack) {
				// A leap to the pose the server stopped at would jolt the rider: the boat gets there in a few even ticks.
				jojo_ripples$handingBack = true;
				jojo_ripples$glidingOn = false;
				jojo_ripples$lerpToward(handoff.x(), handoff.y(), handoff.z(), handoff.yRot(), boat.getXRot(),
						TimeFlowPlayback.handBackSteps(lerpSteps));
			}
			if (lerpSteps <= 0) {
				jojo_ripples$handingBack = false;
				ClientVehicleTimeFlow.handoffTaken(boat);
				jojo_ripples$takeUpMotion(boat, handoff);
			}
		}
		boolean driven = ClientVehicleTimeFlow.isServerDriven(boat);
		float yaw = boat.getYRot();
		original.call(boat);
		if (driven) {
			// A boat turns its riders by this each tick; the one this client steers keeps its own turn in it.
			deltaRotation = Mth.wrapDegrees(boat.getYRot() - yaw);
		}
	}

	// The field let the boat go: this client moves it again, from where the server left it.
	@Unique
	private void jojo_ripples$takeUpMotion(Boat boat, TimeFlowPlayback.Handoff handoff) {
		float turn = Mth.wrapDegrees(handoff.yRot() - boat.getYRot());
		lerpSteps = 0;
		// The old position stays as it is, so this tick's frames glide over what the playback had left to cover.
		boat.setPos(handoff.x(), handoff.y(), handoff.z());
		boat.setYRot(boat.getYRot() + turn);
		boat.setDeltaMovement(handoff.vx(), handoff.vy(), handoff.vz());
		deltaRotation = handoff.turnVelocity();
		Entity driver = boat.getControllingPassenger();
		if (driver != null) {
			driver.setYRot(driver.getYRot() + turn);
			driver.setYHeadRot(driver.getYHeadRot() + turn);
		}
	}

	@Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$keepToPoseStream(double x, double y, double z, float yRot, float xRot, int steps,
			CallbackInfo ci) {
		Boat boat = (Boat) (Object) this;
		if (boat.level().isClientSide && ClientVehicleTimeFlow.playsBack(boat)) {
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
		jojo_ripples$glidingOn = false;
	}

	@Override
	public void jojo_ripples$glideOn(double x, double y, double z, float yRot, float xRot, int steps) {
		jojo_ripples$lerpToward(x, y, z, yRot, xRot, steps);
		jojo_ripples$glidingOn = true;
	}

	@Override
	public boolean jojo_ripples$coversNextPose() {
		boolean covered = jojo_ripples$glidingOn;
		jojo_ripples$glidingOn = false;
		return covered;
	}

	@Override
	public void jojo_ripples$stopLerp() {
		lerpSteps = 0;
	}
}
