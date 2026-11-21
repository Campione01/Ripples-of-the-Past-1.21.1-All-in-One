package rotp.core.mixin.timestop;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

@Mixin(LivingEntity.class)
public abstract class TimeStopFloatTravelMixin implements TimeStopTravel.JumpPowerAccess {
	@Shadow protected boolean jumping;
	@Shadow protected abstract float getJumpPower();

	@Override
	public float jojo_ripples$groundJumpPower() {
		return getJumpPower();
	}

	@Inject(method = "travel", at = @At("HEAD"))
	private void jojo_ripples$applyStoppedTimeAirControls(Vec3 input, CallbackInfo ci) {
		LivingEntity living = (LivingEntity) (Object) this;
		if (living.isControlledByLocalInstance() && TimeStopTravel.gravityOff(living)) {
			living.resetFallDistance();
			if (TimeStopTravel.canHover(living)) {
				Vec3 motion = living.getDeltaMovement();
				int verticalInput = (jumping ? 1 : 0) - (living.isShiftKeyDown() ? 1 : 0);
				living.setDeltaMovement(motion.x, verticalInput * TimeStopTravel.VERTICAL_SPEED, motion.z);
			}
		}
	}

	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getFrictionInfluencedSpeed(F)F"))
	private float jojo_ripples$controlStoppedTimeAirSpeed(LivingEntity living, float friction, Operation<Float> original) {
		float speed = original.call(living, friction);
		return TimeStopTravel.gravityOff(living) && TimeStopTravel.canHover(living)
				? Math.max(speed, living.getSpeed() * 0.25F) : speed;
	}

	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$probeStoppedTimeGroundSupport(LivingEntity living, MoverType type, Vec3 movement,
			Operation<Void> original) {
		if (movement.y == 0.0 && living.onGround() && TimeStopTravel.gravityOff(living)) {
			// Native move needs a downward request to detect support, including stepping onto a slab.
			movement = new Vec3(movement.x, -1.0E-6, movement.z);
		}
		original.call(living, type, movement);
	}

	@ModifyVariable(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("STORE"), ordinal = 0)
	private double jojo_ripples$timeStopFloatTravelGravity(double gravity) {
		if (TimeStopTravel.gravityOff((LivingEntity) (Object) this)) {
			return 0;
		}
		if ((Object) this instanceof Player player) {
			return TimeStopState.travelGravityForTimeStopFloat(player, gravity);
		}
		return gravity;
	}
}
