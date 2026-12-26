package rotp.core.mixin.motiontime;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * EntityTimeRates' MOTION rate r on the vertical motion of a living entity, as in a film slowed 1/r times (the provider
 * scales its speeds by r and its gravity by r squared). In the air: the vertical drag so that a fall tends to r times
 * vanilla's terminal speed, Levitation's speed so that it rises r times as fast, the climb on ladders, vines and powder
 * snow so that each tick rises r times as far, the climbing caps times r, Slow Falling's gravity cap times r squared, and
 * a jump the power that reaches its full height under that gravity and drag. In water and lava: vanilla's sinking rule
 * on the velocity divided by r and the gravity divided by r squared, lava's own sinking likewise, the climb out of water
 * times r, and the lift out of a fluid the power that rises as high as vanilla's. Shrinks aiStep's rest threshold when
 * time flows more slowly, so that a new gravity or movement step survives. At r = 1 every value is vanilla.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMotionTimeMixin {
	private static final double CLIMB_CAP = (double) 0.15F;
	private static final double FLUID_EXIT_BOOST = (double) 0.3F;

	@Shadow private int noJumpDelay;
	@Shadow protected abstract boolean isAffectedByFluids();
	@Unique private double jojo_ripples$jumpCooldown;
	@Unique private double jojo_ripples$travelStartY;

	private float jojo_ripples$motionRate() {
		LivingEntity self = (LivingEntity) (Object) this;
		return self instanceof StandEntity stand && stand.hasOwnerTime() ? 1.0F
				: EntityTimeRates.motionStepRate(self);
	}

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void jojo_ripples$advanceJumpCooldown(CallbackInfo ci) {
		if (noJumpDelay <= 0) {
			jojo_ripples$jumpCooldown = 0.0;
			return;
		}
		jojo_ripples$jumpCooldown -= jojo_ripples$motionRate();
		// Vanilla decrements once immediately after this hook, then checks the integer for zero.
		noJumpDelay = 1 + (int) Math.ceil(Math.max(0.0, jojo_ripples$jumpCooldown));
	}

	@WrapOperation(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
			target = "Lnet/minecraft/world/entity/LivingEntity;noJumpDelay:I"))
	private void jojo_ripples$restartJumpCooldown(LivingEntity self, int delay, Operation<Void> original) {
		// A repeat on the expiry tick carries its overshoot. Landing later starts a fresh interval.
		jojo_ripples$jumpCooldown = Math.max(0.0, delay + Math.min(0.0, jojo_ripples$jumpCooldown));
		original.call(self, (int) Math.ceil(jojo_ripples$jumpCooldown));
	}

	@WrapOperation(method = {"travel", "handleRelativeFrictionAndCalculateMovement"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
			require = 1)
	private void jojo_ripples$travelInStandOwnerTime(LivingEntity self, MoverType type, Vec3 displacement,
			Operation<Void> original) {
		if (self instanceof StandEntity stand && !stand.isFollowingUser()) {
			float rate = stand.ownerTimeMotionRate();
			if (rate != 1.0F) {
				displacement = displacement.scale(rate);
			}
		}
		original.call(self, type, displacement);
	}

	@ModifyConstant(method = "handleRelativeFrictionAndCalculateMovement", constant = @Constant(doubleValue = 0.2))
	private double jojo_ripples$climbSpeed(double speed) {
		float rate = jojo_ripples$motionRate();
		if (rate == 1.0F) {
			return speed;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		return MotionTimeScale.climbSpeed(speed, rate, self.getGravity(), MotionTimeScale.baseGravity(self));
	}

	@ModifyConstant(method = "handleOnClimbable", constant = {
			@Constant(doubleValue = CLIMB_CAP), @Constant(doubleValue = -CLIMB_CAP) })
	private double jojo_ripples$climbCap(double cap) {
		return cap * jojo_ripples$motionRate();
	}

	// travel's first 0.2: climbing out of water against a climbable block
	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = 0.2, ordinal = 0))
	private double jojo_ripples$waterClimbSpeed(double speed) {
		float rate = jojo_ripples$motionRate();
		// set just before the water's drag, which takes r vanilla ticks' share off it (LivingEntityFluidTimeMixin)
		return speed * rate * (double) 0.8F / MotionTimeScale.drag((double) 0.8F,
				MotionTimeScale.fluidDragRate((LivingEntity) (Object) this, rate));
	}

	@Inject(method = "travel", at = @At("HEAD"))
	private void jojo_ripples$rememberTravelStart(Vec3 input, CallbackInfo ci) {
		jojo_ripples$travelStartY = ((LivingEntity) (Object) this).getY();
	}

	// the lift out of water or lava onto a ledge
	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = FLUID_EXIT_BOOST))
	private double jojo_ripples$fluidExitBoost(double speed) {
		float rate = jojo_ripples$motionRate();
		if (rate == 1.0F) {
			return speed;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		double startY = jojo_ripples$travelStartY;
		return MotionTimeScale.liftPower(speed, self.getGravity(), MotionTimeScale.baseGravity(self), rate, startY,
				self.getY(), jojo_ripples$fluidSurface(self, startY));
	}

	// The surface of the fluid in the feet's column where the tick began, NaN for none.
	@Unique
	private static double jojo_ripples$fluidSurface(LivingEntity self, double startY) {
		Level level = self.level();
		BlockPos.MutableBlockPos pos = BlockPos.containing(self.getX(), startY, self.getZ()).mutable();
		var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			return Double.NaN;
		}
		FluidState fluid = chunk.getFluidState(pos);
		if (fluid.isEmpty()) {
			return Double.NaN;
		}
		while (pos.getY() <= self.getY()) {
			FluidState above = chunk.getFluidState(pos.above());
			if (above.isEmpty()) {
				break;
			}
			pos.move(0, 1, 0);
			fluid = above;
		}
		return pos.getY() + fluid.getHeight(level, pos);
	}

	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = 0.01))
	private double jojo_ripples$slowFallingGravityCap(double cap) {
		float rate = jojo_ripples$motionRate();
		return rate == 1.0F ? cap : MotionTimeScale.slowFallingCap(cap, rate);
	}

	// levitation keeps vanilla's 0.2 share of the way a tick; its speed gives r times vanilla's steady rise at the air drag
	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = 0.05))
	private double jojo_ripples$levitationSpeed(double speed) {
		float rate = jojo_ripples$motionRate();
		return rate == 1.0F ? speed : speed * MotionTimeScale.levitationSpeedFactor(rate);
	}

	// A slowed glide applies a fraction of a vanilla tick's drag on each axis.
	@WrapOperation(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;"),
			slice = @Slice(from = @At(value = "INVOKE",
					target = "Lnet/minecraft/world/entity/LivingEntity;isFallFlying()Z"),
					to = @At(value = "FIELD", ordinal = 0,
							target = "Lnet/minecraft/world/effect/MobEffects;LEVITATION:Lnet/minecraft/core/Holder;")))
	private Vec3 jojo_ripples$glideDrag(Vec3 motion, double x, double y, double z, Operation<Vec3> original) {
		float rate = jojo_ripples$motionRate();
		return rate < 1.0F
				? original.call(motion, Math.pow(x, rate), Math.pow(y, rate), Math.pow(z, rate))
				: original.call(motion, x, y, z);
	}

	// the vertical drag at the end of the air branch, after Levitation (the elytra's 0.98 comes before it)
	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = MotionTimeScale.AIR_DRAG),
			slice = @Slice(from = @At(value = "FIELD",
					target = "Lnet/minecraft/world/effect/MobEffects;LEVITATION:Lnet/minecraft/core/Holder;")))
	private double jojo_ripples$airDrag(double drag) {
		float rate = jojo_ripples$motionRate();
		return rate == 1.0F ? drag : MotionTimeScale.airDrag(rate);
	}

	// water's and shallow lava's sinking rule (gravity / 16, the 0.003 floor) on the velocity in vanilla's units
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;"
			+ "getFluidFallingAdjustedMovement(DZLnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 jojo_ripples$fluidFallingAtRate(LivingEntity self, double gravity, boolean isFalling, Vec3 motion,
			Operation<Vec3> original) {
		float rate = jojo_ripples$motionRate();
		if (rate == 1.0F || !(rate > 0.0F)) {
			return original.call(self, gravity, isFalling, motion);
		}
		Vec3 vanillaUnits = new Vec3(motion.x, motion.y / rate, motion.z);
		double vanillaGravity = gravity / ((double) rate * rate);
		Vec3 adjusted = original.call(self, vanillaGravity, isFalling, vanillaUnits);
		if (adjusted == vanillaUnits) {
			return motion;
		}
		double y = adjusted.y * rate;
		if (adjusted.y == vanillaUnits.y - vanillaGravity / 16.0) {
			// The sink is a push, after a drag of r vanilla ticks (LivingEntityFluidTimeMixin); a set speed is not.
			float dragRate = MotionTimeScale.fluidDragRate(self, rate);
			y = motion.y + (y - motion.y) * MotionTimeScale.pushFactor((double) 0.8F, dragRate);
		}
		return new Vec3(adjusted.x, y, adjusted.z);
	}

	// lava's own sinking, -gravity / 4 a tick, in vanilla's units: -gravity / (4 r)
	@ModifyConstant(method = "travel", constant = @Constant(doubleValue = 4.0))
	private double jojo_ripples$lavaSinkDivisor(double divisor) {
		return divisor * jojo_ripples$motionRate();
	}

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(D)D", ordinal = 0))
	private double jojo_ripples$restThresholdX(double magnitude) {
		return jojo_ripples$restThreshold(magnitude, Axis.X);
	}

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(D)D", ordinal = 1))
	private double jojo_ripples$restThresholdY(double magnitude) {
		return jojo_ripples$restThreshold(magnitude, Axis.Y);
	}

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(D)D", ordinal = 2))
	private double jojo_ripples$restThresholdZ(double magnitude) {
		return jojo_ripples$restThreshold(magnitude, Axis.Z);
	}

	private double jojo_ripples$restThreshold(double magnitude, Axis axis) {
		if (magnitude == 0.0) {
			return magnitude;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		float multiplier = TimeFlowPlayerActions.motionRate(self);
		if (multiplier != 1.0F && self.isControlledByLocalInstance()
				&& MotionTimeScale.usesFluidTravel(self, isAffectedByFluids())) {
			Axis vertical = DirectionalGravityRuntime.isLocalFrame(self) ? Axis.Y
					: DirectionalGravityApi.getEffectiveDirection(self).getAxis();
			if (axis != vertical) {
				// The fluid cutoff was tuned for world-tick velocity, including its carry between steps.
				magnitude *= multiplier;
			}
		}
		if (!(magnitude < LivingEntity.MIN_MOVEMENT_DISTANCE)) {
			return magnitude;
		}
		float rate = jojo_ripples$motionRate();
		if (rate < 1.0F && (self.isInWater() || self.isInLava())) {
			// A fluid's push from rest is r times vanilla's raised by LivingEntityFluidTimeMixin's factor, under r there.
			float dragRate = MotionTimeScale.fluidDragRate(self, rate);
			return magnitude / (rate * MotionTimeScale.pushFactor((double) 0.8F, dragRate));
		}
		if (rate < 1.0F && EntityTimeRates.fieldRate(EntityTimeRates.Channel.MOTION, self) < 1.0F) {
			// A field scales acceleration by r squared. At 1/40, a linear dead zone would erase the first fall step.
			return magnitude / ((double) rate * rate);
		}
		return rate < 1.0F ? magnitude / rate : magnitude;
	}

	@ModifyReturnValue(method = "getJumpPower(F)F", at = @At("RETURN"))
	private float jojo_ripples$jumpHeight(float power) {
		float rate = jojo_ripples$motionRate();
		if (rate == 1.0F || !(rate > 0.0F)) {
			return power;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		float bonus = self.getJumpBoostPower();
		return (float) MotionTimeScale.jumpPower(power - bonus, bonus, self.getGravity(), MotionTimeScale.baseGravity(self),
				rate);
	}
}
