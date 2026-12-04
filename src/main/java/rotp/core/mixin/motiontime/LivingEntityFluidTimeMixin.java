package rotp.core.mixin.motiontime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * EntityTimeRates' MOTION rate r on a living entity in water and lava: a tick holds r vanilla ticks of the fluid's drag
 * ({@link MotionTimeScale#drag}), and each push the provider already scales by r is raised by
 * {@link MotionTimeScale#pushFactor} so that the steady speeds stay r times vanilla's. Swimming, wading, sinking, the kick
 * up and a fall back in then take 1/r times as many ticks as vanilla's and cover the same ground; above rate 1 a fall
 * that meets a fluid within a tick stops there and spends the rest of the tick in it. At r = 1 every value is vanilla.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFluidTimeMixin {
	private static final double FLUID_VERTICAL_DRAG = (double) 0.8F;
	private static final double LAVA_DRAG = 0.5;

	@Shadow protected abstract boolean isAffectedByFluids();
	@Shadow private float getFrictionInfluencedSpeed(float friction) { throw new AssertionError(); }

	// A fall in the air that reaches a fluid within a tick above rate 1: the share of the tick it was in the air, the
	// fluid's vertical drag and its fall speed before gravity. NaN: none in this tick.
	@Unique private double jojo_ripples$airShare = Double.NaN;
	@Unique private double jojo_ripples$enteredDrag;
	@Unique private double jojo_ripples$fallBeforeGravity;
	@Unique private DryMotion jojo_ripples$dryMotion;
	@Unique private float jojo_ripples$takeoffRemainder;
	@Unique private float jojo_ripples$takeoffFriction;

	private record DryMotion(float rate, Vec3 input, Vec3 initialVelocity, float blockFriction, boolean onGround) {}

	@WrapMethod(method = "travel")
	private void jojo_ripples$mediumMotionUnits(Vec3 input, Operation<Void> original) {
		LivingEntity self = (LivingEntity) (Object) this;
		float rate = TimeFlowPlayerActions.motionRate(self);
		if (rate == 1.0F || !self.isControlledByLocalInstance()) {
			jojo_ripples$takeoffRemainder = 0.0F;
			original.call(input);
			return;
		}
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(self)) {
			FluidState fluid = self.level().getFluidState(self.blockPosition());
			boolean wet = isAffectedByFluids() && !self.canStandOnFluid(fluid)
					&& (self.isInWater() || self.isInLava() || self.isInFluidType(fluid));
			if (!wet && !self.isFallFlying()) {
				original.call(input);
				return;
			}
			jojo_ripples$takeoffRemainder = 0.0F;
			// The other travel branches still run on world-tick velocity. Outside travel, horizontal writes and
			// the ordinary velocity packets use vanilla units, including a replacement or an additive impulse.
			self.setDeltaMovement(self.getDeltaMovement().multiply(rate, 1.0, rate));
			try {
				original.call(input);
			}
			finally {
				self.setDeltaMovement(self.getDeltaMovement().multiply(1.0 / rate, 1.0, 1.0 / rate));
			}
		}
	}

	@WrapOperation(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 jojo_ripples$integrateDryTravel(LivingEntity living, Vec3 input, float friction, Operation<Vec3> original) {
		float rate = TimeFlowPlayerActions.motionRate(living);
		if (!(living instanceof Player player) || rate == 1.0F || player.getAbilities().flying
				|| living.shouldDiscardFriction() || living.onClimbable()
				|| living.getInBlockState().is(Blocks.COBWEB) || living.getInBlockState().is(Blocks.POWDER_SNOW)) {
			jojo_ripples$takeoffRemainder = 0.0F;
			return original.call(living, input, friction);
		}
		boolean grounded = living.onGround();
		double firstDrag = grounded ? friction * 0.91F : 0.91F;
		if (!(firstDrag > 0.0 && firstDrag < 1.0)) {
			return original.call(living, input, friction);
		}
		DryMotion previous = jojo_ripples$dryMotion;
		jojo_ripples$dryMotion = new DryMotion(rate, input, living.getDeltaMovement(), friction, grounded);
		try {
			Vec3 integrated = original.call(living, input, friction);
			// Vanilla's final X/Z multiply is outside the helper. The film steps already applied drag.
			return integrated.multiply(1.0 / firstDrag, 1.0, 1.0 / firstDrag);
		}
		finally {
			jojo_ripples$dryMotion = previous;
		}
	}

	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"))
	private void jojo_ripples$vanillaDryInput(LivingEntity living, float speed, Vec3 input, Operation<Void> original) {
		if (jojo_ripples$dryMotion != null) {
			speed = jojo_ripples$takeoffRemainder > 0.0F ? jojo_ripples$unfinishedTakeoffSpeed(living)
					: speed / jojo_ripples$dryInputMultiplier(living, jojo_ripples$dryMotion.rate());
		}
		original.call(living, speed, input);
	}

	private static float jojo_ripples$dryInputMultiplier(LivingEntity living, float rate) {
		return living.onGround() ? TimeFlowPlayerActions.appliedMovementMultiplier(living) : rate;
	}

	private float jojo_ripples$unfinishedTakeoffSpeed(LivingEntity living) {
		float friction = jojo_ripples$takeoffFriction;
		return living.getSpeed() / TimeFlowPlayerActions.appliedMovementMultiplier(living)
				* (0.21600002F / (friction * friction * friction));
	}

	@Inject(method = "travel", at = @At("HEAD"))
	private void jojo_ripples$forgetFluidEntry(Vec3 input, CallbackInfo ci) {
		jojo_ripples$airShare = Double.NaN;
	}

	/**
	 * A tick above rate 1 holds several vanilla ticks of a fall, but vanilla meets a water or lava surface at the first
	 * of them that crosses it, and the fluid's drag takes the rest. Moved whole, the fall would carry the being into
	 * the fluid at the speed of the air, as far as a whole tick of the air takes it; the next tick then moves that
	 * speed again before any drag. So the fall stops where it meets the fluid, and the rest of the tick is the fluid's.
	 */
	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
			require = 1)
	private void jojo_ripples$meetFluidWithinTheTick(LivingEntity self, MoverType type, Vec3 displacement,
			Operation<Void> original) {
		if (jojo_ripples$dryMotion != null) {
			jojo_ripples$moveDryFilm(self, type, displacement, original);
			return;
		}
		float rate = jojo_ripples$fluidMotionRate();
		int parts = (int) Math.ceil(rate - 1.0E-4);
		if (parts < 2 || !(displacement.y < 0.0) || self.onGround() || !isAffectedByFluids() || self.isInWater()
				|| self.isInLava()) {
			original.call(self, type, displacement);
			return;
		}
		Vec3 piece = displacement.scale(1.0 / parts);
		for (int part = 1; part <= parts; part++) {
			double before = self.getY();
			original.call(self, type, piece);
			double surface = jojo_ripples$fluidSurfaceAtFeet(self);
			if (!Double.isNaN(surface)) {
				// Where in this part the feet crossed the surface.
				double crossed = before > self.getY() ? Mth.clamp((before - surface) / (before - self.getY()), 0.0, 1.0) : 1.0;
				jojo_ripples$airShare = (part - 1 + crossed) / parts;
				jojo_ripples$enteredDrag = jojo_ripples$fluidDragAtFeet(self);
				jojo_ripples$fallBeforeGravity = displacement.y;
				return;
			}
		}
	}

	private void jojo_ripples$moveDryFilm(LivingEntity self, MoverType type, Vec3 displacement, Operation<Void> move) {
		DryMotion motion = jojo_ripples$dryMotion;
		Vec3 velocity = motion.initialVelocity();
		Vec3 push = displacement.subtract(velocity);
		boolean fallingIntoFluid = displacement.y < 0 && !motion.onGround() && isAffectedByFluids();
		float rate = motion.rate();
		for (float elapsed = 0.0F; elapsed < rate;) {
			boolean finishingTakeoff = jojo_ripples$takeoffRemainder > 0.0F;
			float part = Math.min(finishingTakeoff ? jojo_ripples$takeoffRemainder : 1.0F, rate - elapsed);
			float friction = motion.blockFriction();
			if (elapsed > 0.0F) {
				BlockPos below = self.getBlockPosBelowThatAffectsMyMovement();
				friction = self.level().getBlockState(below).getFriction(self.level(), below, self);
				velocity = self.getDeltaMovement();
				float speed = finishingTakeoff ? jojo_ripples$unfinishedTakeoffSpeed(self)
						: getFrictionInfluencedSpeed(friction) / jojo_ripples$dryInputMultiplier(self, rate);
				self.moveRelative(speed, motion.input());
				push = self.getDeltaMovement().subtract(velocity);
			}
			boolean wasGrounded = self.onGround();
			if (finishingTakeoff) {
				friction = jojo_ripples$takeoffFriction;
			}
			double drag = finishingTakeoff || wasGrounded ? friction * 0.91F : 0.91F;
			double kept = part == 1.0F ? drag : MotionTimeScale.drag(drag, part);
			double moveY = displacement.y * (part / rate);
			// From rest the first vanilla move can have zero Y. Its following move probes the supporting floor.
			if (elapsed > 0.0F && moveY == 0.0 && motion.onGround() && self.getGravity() > 0.0) {
				moveY = -1.0E-6;
			}
			Vec3 step;
			Vec3 beforeDrag;
			if (part == 1.0F) {
				step = velocity.add(push);
				beforeDrag = step;
			}
			else {
				double sum = MotionTimeScale.pushFactor(drag, part);
				double inputDistance = drag == 1.0 ? part * (part + 1.0) / 2.0 : (part - drag * sum) / (1.0 - drag);
				step = velocity.scale(sum).add(push.scale(inputDistance));
				beforeDrag = velocity.add(push.scale(kept == 0.0 ? 0.0 : drag * sum / kept));
			}
			self.setDeltaMovement(beforeDrag.x, elapsed == 0.0F ? displacement.y : velocity.y, beforeDrag.z);
			double beforeY = self.getY();
			move.call(self, type, new Vec3(step.x, moveY, step.z));
			Vec3 after = self.getDeltaMovement();
			self.setDeltaMovement(after.x * kept, after.y, after.z * kept);
			if (finishingTakeoff) {
				jojo_ripples$takeoffRemainder -= part;
			}
			else if (wasGrounded && !self.onGround() && moveY > 0.0 && part < 1.0F) {
				// The first vanilla jump step uses ground input and drag all the way to its film boundary.
				jojo_ripples$takeoffRemainder = 1.0F - part;
				jojo_ripples$takeoffFriction = friction;
			}
			if (fallingIntoFluid && rate > 1.0F) {
				double surface = jojo_ripples$fluidSurfaceAtFeet(self);
				if (!Double.isNaN(surface)) {
					double crossed = beforeY > self.getY()
							? Mth.clamp((beforeY - surface) / (beforeY - self.getY()), 0.0, 1.0) : 1.0;
					jojo_ripples$airShare = (elapsed + part * crossed) / rate;
					jojo_ripples$enteredDrag = jojo_ripples$fluidDragAtFeet(self);
					jojo_ripples$fallBeforeGravity = displacement.y;
					return;
				}
			}
			elapsed += part;
		}
	}

	@Inject(method = "travel", at = @At("TAIL"))
	private void jojo_ripples$restOfTheTickInTheFluid(Vec3 input, CallbackInfo ci) {
		double airShare = jojo_ripples$airShare;
		if (Double.isNaN(airShare)) {
			return;
		}
		jojo_ripples$airShare = Double.NaN;
		LivingEntity self = (LivingEntity) (Object) this;
		float rate = jojo_ripples$fluidMotionRate();
		double kept = Math.pow(jojo_ripples$enteredDrag, rate * (1.0 - airShare));
		Vec3 motion = self.getDeltaMovement();
		// The air's gravity for its share of the tick only; the fluid's drag for the rest.
		double fall = jojo_ripples$fallBeforeGravity - airShare * self.getGravity();
		self.setDeltaMovement(motion.x * kept, fall * kept, motion.z * kept);
	}

	// The height of the surface of the fluid the being's feet are in, NaN for none.
	private static double jojo_ripples$fluidSurfaceAtFeet(LivingEntity self) {
		BlockPos feet = BlockPos.containing(self.getX(), self.getY(), self.getZ());
		FluidState fluid = self.level().getFluidState(feet);
		double surface = feet.getY() + fluid.getHeight(self.level(), feet);
		return fluid.isEmpty() || !(self.getY() < surface) ? Double.NaN : surface;
	}

	// The vertical drag of the fluid the being's feet are in.
	private static double jojo_ripples$fluidDragAtFeet(LivingEntity self) {
		return self.level().getFluidState(BlockPos.containing(self.getX(), self.getY(), self.getZ())).is(FluidTags.LAVA)
				? LAVA_DRAG : FLUID_VERTICAL_DRAG;
	}

	private float jojo_ripples$fluidDragRate() {
		return MotionTimeScale.fluidDragRate((LivingEntity) (Object) this, jojo_ripples$fluidMotionRate());
	}

	private float jojo_ripples$fluidMotionRate() {
		LivingEntity self = (LivingEntity) (Object) this;
		return self instanceof StandEntity stand && stand.hasOwnerTime() ? 1.0F
				: EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, self);
	}

	// travel's water drag: (f4, 0.8, f4)
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$waterDragAtRate(Vec3 motion, double x, double y, double z, Operation<Vec3> original) {
		float rate = jojo_ripples$fluidDragRate();
		return original.call(motion, MotionTimeScale.drag(x, rate), MotionTimeScale.drag(y, rate),
				MotionTimeScale.drag(z, rate));
	}

	// travel's drag in shallow lava: (0.5, 0.8, 0.5)
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$shallowLavaDragAtRate(Vec3 motion, double x, double y, double z, Operation<Vec3> original) {
		float rate = jojo_ripples$fluidDragRate();
		return original.call(motion, MotionTimeScale.drag(x, rate), MotionTimeScale.drag(y, rate),
				MotionTimeScale.drag(z, rate));
	}

	// travel's drag in deep lava: 0.5
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/phys/Vec3;scale(D)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$deepLavaDragAtRate(Vec3 motion, double drag, Operation<Vec3> original) {
		return original.call(motion, MotionTimeScale.drag(drag, jojo_ripples$fluidDragRate()));
	}

	// travel's swimming push in water, against the horizontal drag f4 it computed just before
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$waterPushAtRate(LivingEntity entity, float speed, Vec3 input, Operation<Void> original,
			@Local(ordinal = 0) float horizontalDrag) {
		float rate = jojo_ripples$fluidDragRate();
		original.call(entity, (float) (speed * MotionTimeScale.pushFactor(horizontalDrag, rate)), input);
	}

	// travel's push in lava
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$lavaPushAtRate(LivingEntity entity, float speed, Vec3 input, Operation<Void> original) {
		float rate = jojo_ripples$fluidDragRate();
		original.call(entity, (float) (speed * MotionTimeScale.pushFactor(LAVA_DRAG, rate)), input);
	}

	// lava's own sinking, after its drag: 0.8 when shallow, 0.5 when deep
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$lavaSinkAtRate(Vec3 motion, double x, double y, double z, Operation<Vec3> original) {
		float rate = jojo_ripples$fluidDragRate();
		if (rate == 1.0F) {
			return original.call(motion, x, y, z);
		}
		LivingEntity self = (LivingEntity) (Object) this;
		double drag = self.getFluidHeight(FluidTags.LAVA) <= self.getFluidJumpThreshold() ? FLUID_VERTICAL_DRAG : LAVA_DRAG;
		return original.call(motion, x, y * MotionTimeScale.pushFactor(drag, rate), z);
	}

	// the kick up a fluid while jumping in it
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;jumpInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V"),
			require = 1)
	private void jojo_ripples$fluidKickAtRate(LivingEntity entity, FluidType fluid, Operation<Void> original) {
		float rate = jojo_ripples$fluidDragRate();
		if (rate == 1.0F) {
			original.call(entity, fluid);
			return;
		}
		double factor = MotionTimeScale.pushFactor(
				fluid == NeoForgeMod.LAVA_TYPE.value() ? LAVA_DRAG : FLUID_VERTICAL_DRAG, rate);
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(entity)) {
			double before = entity.getDeltaMovement().y;
			original.call(entity, fluid);
			Vec3 after = entity.getDeltaMovement();
			entity.setDeltaMovement(after.x, before + (after.y - before) * factor, after.z);
		}
	}
}
