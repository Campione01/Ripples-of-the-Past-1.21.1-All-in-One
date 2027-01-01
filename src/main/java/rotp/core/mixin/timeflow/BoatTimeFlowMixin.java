package rotp.core.mixin.timeflow;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.TimeFlowPlayback;
import rotp.core.subsystems.time.TimeFlowVehicleSync;
import rotp.core.subsystems.time.TimeFlowVehicles;
import rotp.core.subsystems.timestop.TimeStopState;

@Mixin(Boat.class)
public abstract class BoatTimeFlowMixin implements TimeFlowVehicles.DriverPoses {
	@Shadow private Boat.Status status;
	@Shadow private Boat.Status oldStatus;
	@Shadow private float deltaRotation;

	@Shadow private Boat.Status getStatus() { throw new AssertionError(); }
	@Shadow private void floatBoat() { throw new AssertionError(); }
	@Shadow private void controlBoat() { throw new AssertionError(); }

	// Native seat alignment reads deltaRotation once per server tick.
	@Unique private float jojo_ripples$simulationTurnVelocity = Float.NaN;
	// The yaw a tick ago while the driver's client steers: its turn a tick is the turn velocity the server never kept.
	@Unique private float jojo_ripples$steeredYaw = Float.NaN;
	// Since a field below rate 1 took the driven boat over: its ticks, and whether it has taken a step of its own.
	@Unique private int jojo_ripples$fieldTicks;
	@Unique private boolean jojo_ripples$fieldStepped = true;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/Boat;isControlledByLocalInstance()Z"))
	private boolean jojo_ripples$useServerMotionInField(Boat boat, Operation<Boolean> original,
			@Share("boatFieldRate") LocalFloatRef fieldRate) {
		float rate = TimeFlowVehicles.motionRate(boat);
		fieldRate.set(rate);
		if (!Float.isNaN(rate)) {
			if (Float.isNaN(jojo_ripples$simulationTurnVelocity)
					&& boat.getControllingPassenger() instanceof ServerPlayer driver) {
				// The driver's client moved the boat until now, and the server kept neither its speed nor its turn.
				boat.setDeltaMovement(driver.getKnownMovement());
				jojo_ripples$fieldTicks = 0;
				jojo_ripples$fieldStepped = !(rate < 1.0F);
				deltaRotation = Float.isNaN(jojo_ripples$steeredYaw)
						? 0.0F : Mth.wrapDegrees(boat.getYRot() - jojo_ripples$steeredYaw);
			}
			TimeFlowVehicleSync.beforeMotion(boat, rate);
			return true;
		}
		if (!boat.level().isClientSide) {
			if (!Float.isNaN(jojo_ripples$simulationTurnVelocity)) {
				TimeFlowVehicleSync.handBack(boat, jojo_ripples$simulationTurnVelocity);
				if (boat.getControllingPassenger() instanceof ServerPlayer driver) {
					// Its client steers again at one step a tick: a field entered again at once starts from that.
					driver.setKnownMovement(boat.getDeltaMovement());
				}
				deltaRotation = boat.getControllingPassenger() instanceof Player ? 0.0F : jojo_ripples$simulationTurnVelocity;
				jojo_ripples$simulationTurnVelocity = Float.NaN;
			}
			else {
				TimeFlowVehicleSync.beforeMotion(boat, rate);
			}
			jojo_ripples$steeredYaw = boat.getYRot();
		}
		return original.call(boat);
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/Boat;floatBoat()V"))
	private void jojo_ripples$floatWithNativeMotion(Boat boat, Operation<Void> original,
			@Share("boatFieldRate") LocalFloatRef fieldRate) {
		if (Float.isNaN(fieldRate.get())) {
			original.call(boat);
		}
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/vehicle/Boat;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
	private void jojo_ripples$advanceBoatMotion(Boat boat, MoverType mover, Vec3 movement, Operation<Void> original,
			@Share("boatFieldRate") LocalFloatRef fieldRate) {
		float rate = fieldRate.get();
		if (Float.isNaN(rate)) {
			original.call(boat, mover, movement);
			return;
		}

		ServerLevel level = (ServerLevel) boat.level();
		Vec3 start = boat.position();
		float startingYaw = boat.getYRot();
		if (!Float.isNaN(jojo_ripples$simulationTurnVelocity)) {
			deltaRotation = jojo_ripples$simulationTurnVelocity;
		}
		jojo_ripples$fieldTicks++;
		int steps = TimeFlowVehicles.steps(level, boat, rate);
		for (int step = 0; step < steps; step++) {
			if (step > 0) {
				if (!TimeFlowVehicles.takeExtraStep(level, boat, rate)) {
					break;
				}
				oldStatus = status;
				status = getStatus();
			}
			jojo_ripples$fieldStepped = true;
			floatBoat();
			if (boat.getControllingPassenger() instanceof ServerPlayer driver
					&& !TimeStopState.shouldFreezeOnServer(driver) && !EntityTimeRates.isPersonallyFrozen(driver)) {
				// The vanilla mounted-input packet already supplies these validated axes.
				boat.setInput(driver.xxa > 0, driver.xxa < 0, driver.zza > 0, driver.zza < 0);
				controlBoat();
			}
			original.call(boat, mover, boat.getDeltaMovement());
		}
		jojo_ripples$simulationTurnVelocity = deltaRotation;
		deltaRotation = Mth.wrapDegrees(boat.getYRot() - startingYaw);

		if (!boat.isRemoved()) {
			TimeFlowVehicleSync.afterMotion(boat);
			if (boat.getControllingPassenger() instanceof ServerPlayer driver
					&& driver.getRootVehicle() == boat && driver.connection != null) {
				driver.setKnownMovement(boat.position().subtract(start));
				driver.connection.send(new ClientboundMoveVehiclePacket(boat));
			}
		}
	}

	// A boat stopped in its turn keeps the turn for when time resumes; a rider who moves in the stop is not turned by it.
	@ModifyExpressionValue(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
			at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/vehicle/Boat;deltaRotation:F", opcode = Opcodes.GETFIELD),
			require = 2)
	private float jojo_ripples$keepTurnInStoppedTime(float turn) {
		Boat boat = (Boat) (Object) this;
		boolean held = boat.level().isClientSide ? TimeStopState.shouldFreezeClientEntity(boat) : TimeStopState.shouldFreezeOnServer(boat);
		return held ? 0.0F : turn;
	}

	@Override
	public boolean jojo_ripples$takesDriverPose() {
		return TimeFlowPlayback.takesDriverPose(jojo_ripples$fieldTicks, jojo_ripples$fieldStepped);
	}
}
