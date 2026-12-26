package rotp.core.mixin.motiontime;

import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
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
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.subsystems.time.MotionFilmStep;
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
public abstract class LivingEntityFluidTimeMixin implements MotionFilmStep.Holder, MotionFilmStep.GlideBoost {
	private static final double FLUID_VERTICAL_DRAG = (double) 0.8F;
	private static final double LAVA_DRAG = 0.5;
	private static final float GLIDE_SHARE_EPSILON = 1.0E-6F;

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
	@Unique private float jojo_ripples$filmStep;
	@Unique private float jojo_ripples$filmRate = 1.0F;
	@Unique private boolean jojo_ripples$rocketBoost;
	// A vanilla glide tick a field tick began but did not finish: its move and the share of it still to come.
	@Unique private Vec3 jojo_ripples$glideRest;
	@Unique private float jojo_ripples$glideRestShare;
	@Unique private float jojo_ripples$glideMoveShare = 1.0F;

	private record DryMotion(float rate, Vec3 input, Vec3 initialVelocity, float blockFriction, boolean onGround) {}

	@WrapMethod(method = "travel")
	private void jojo_ripples$mediumMotionUnits(Vec3 input, Operation<Void> original) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self instanceof Player player) {
			((TimeFlowPlayerActions.FluidCurrent) player).jojo_ripples$setFluidCarry(1.0);
		}
		float rate = TimeFlowPlayerActions.motionRate(self);
		if (rate == 1.0F || !self.isControlledByLocalInstance()) {
			jojo_ripples$takeoffRemainder = 0.0F;
			jojo_ripples$glideRest = null;
			jojo_ripples$rocketBoost = false;
			original.call(input);
			return;
		}
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(self)) {
			boolean fluid = MotionTimeScale.usesFluidTravel(self, isAffectedByFluids());
			if (fluid || !self.isFallFlying()) {
				jojo_ripples$glideRest = null;
				jojo_ripples$rocketBoost = false;
			}
			if (!fluid && !self.isFallFlying()) {
				original.call(input);
				return;
			}
			jojo_ripples$takeoffRemainder = 0.0F;
			if (!fluid) {
				jojo_ripples$glideOnTheFilm(self, input, rate, original);
				return;
			}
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

	/**
	 * A field player's glide is vanilla's, a vanilla tick at a time, in vanilla units: the tick runs the elytra branch
	 * once for each vanilla tick that begins in it, with that tick's gravity and drag, and moves the player along each
	 * vanilla tick's move by the share of it the tick spans. One begun near the end of a tick moves on in the next. So
	 * at any rate the player is where vanilla's glider is at each vanilla tick. A glide that ends within the tick, on
	 * the ground or in a fluid, ends the tick there.
	 */
	private void jojo_ripples$glideOnTheFilm(LivingEntity self, Vec3 input, float rate, Operation<Void> original) {
		// A boost waits for the next vanilla tick: the rocket may tick before the player or after it, or more slowly.
		boolean boosted = jojo_ripples$rocketBoost;
		Vec3 start = self.getDeltaMovement();
		self.setDeltaMovement(start.x, start.y / rate, start.z);
		try {
			float left = rate;
			if (jojo_ripples$glideRest != null) {
				float share = Math.min(left, jojo_ripples$glideRestShare);
				jojo_ripples$moveOnTheRest(self, share, null);
				left -= share;
				jojo_ripples$glideRestShare -= share;
				if (jojo_ripples$glideRestShare <= GLIDE_SHARE_EPSILON || jojo_ripples$glideEnded(self)) {
					jojo_ripples$glideRest = null;
				}
				if (jojo_ripples$glideEnded(self)) {
					return;
				}
			}
			for (boolean first = true; left > GLIDE_SHARE_EPSILON; first = false) {
				float share = Math.min(1.0F, left);
				if (!first) {
					ForeignMotion.replayGlideTick(self);
				}
				jojo_ripples$filmStep = 1.0F;
				jojo_ripples$filmRate = rate;
				jojo_ripples$glideMoveShare = share;
				if (boosted) {
					jojo_ripples$rocketBoost = false;
					self.setDeltaMovement(MotionFilmStep.rocketBoost(self.getDeltaMovement(), self.getLookAngle()));
				}
				try {
					original.call(input);
				}
				finally {
					jojo_ripples$filmStep = 0.0F;
					jojo_ripples$glideMoveShare = 1.0F;
				}
				left -= share;
				if (jojo_ripples$glideEnded(self)) {
					jojo_ripples$glideRest = null;
					break;
				}
			}
		}
		finally {
			Vec3 end = self.getDeltaMovement();
			self.setDeltaMovement(end.x, end.y * rate, end.z);
		}
	}

	private boolean jojo_ripples$glideEnded(LivingEntity self) {
		return !self.isFallFlying() || self.onGround() || MotionTimeScale.usesFluidTravel(self, isAffectedByFluids());
	}

	// The elytra branch's move: a vanilla tick begun with less than a whole one left of the field tick moves that share
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 2,
			target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
			require = 1)
	private void jojo_ripples$glideMoveOverItsShare(LivingEntity self, MoverType type, Vec3 displacement,
			Operation<Void> original) {
		float share = jojo_ripples$glideMoveShare;
		if (share >= 1.0F) {
			original.call(self, type, displacement);
			return;
		}
		jojo_ripples$glideRest = displacement;
		jojo_ripples$glideRestShare = 1.0F;
		jojo_ripples$moveOnTheRest(self, share, (moved) -> original.call(self, type, moved));
		jojo_ripples$glideRestShare = 1.0F - share;
	}

	// Moves a share of the rest of the vanilla tick's move; an axis that met a block moves no further.
	private void jojo_ripples$moveOnTheRest(LivingEntity self, float share, Consumer<Vec3> move) {
		Vec3 rest = jojo_ripples$glideRest;
		Vec3 step = rest.scale(share);
		Vec3 from = self.position();
		if (move != null) {
			move.accept(step);
		}
		else {
			self.move(MoverType.SELF, step);
		}
		Vec3 moved = self.position().subtract(from);
		jojo_ripples$glideRest = new Vec3(jojo_ripples$stopped(step.x, moved.x) ? 0.0 : rest.x,
				jojo_ripples$stopped(step.y, moved.y) ? 0.0 : rest.y, jojo_ripples$stopped(step.z, moved.z) ? 0.0 : rest.z);
	}

	private static boolean jojo_ripples$stopped(double asked, double moved) {
		return Math.abs(asked - moved) > 1.0E-7 * Math.max(1.0, Math.abs(asked));
	}

	@Override
	public void jojo_ripples$boostNextGlide() {
		jojo_ripples$rocketBoost = true;
	}

	@Override
	public float jojo_ripples$filmStep() {
		return jojo_ripples$filmStep;
	}

	@Override
	public float jojo_ripples$filmRate() {
		return jojo_ripples$filmRate;
	}

	@ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getGravity()D"), require = 1)
	private double jojo_ripples$gravityOfTheFilmStep(double gravity) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (jojo_ripples$filmStep == 0.0F) {
			// The held lift first: only a field player has one, and the fluid lookup is not free.
			double lift = ForeignMotion.heldLift(self);
			return lift != 0.0 && !MotionTimeScale.usesFluidTravel(self, isAffectedByFluids()) ? gravity - lift : gravity;
		}
		return gravity * MotionFilmStep.gravityScale(self);
	}

	@WrapOperation(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 jojo_ripples$integrateDryTravel(LivingEntity living, Vec3 input, float friction, Operation<Vec3> original) {
		float rate = TimeFlowPlayerActions.motionRate(living);
		if (!(living instanceof Player) || rate == 1.0F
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
				jojo_ripples$fallBeforeGravity = displacement.y;
				return;
			}
		}
	}

	private void jojo_ripples$moveDryFilm(LivingEntity self, MoverType type, Vec3 displacement, Operation<Void> move) {
		DryMotion motion = jojo_ripples$dryMotion;
		// Another mod's push of every tick is a push of each vanilla tick, like the input, not a velocity.
		Vec3 velocity = motion.initialVelocity().subtract(ForeignMotion.heldPush(self));
		Vec3 push = displacement.subtract(velocity);
		boolean fallingIntoFluid = displacement.y < 0 && !motion.onGround() && isAffectedByFluids();
		float rate = motion.rate();
		for (float elapsed = 0.0F; elapsed < rate;) {
			boolean finishingTakeoff = jojo_ripples$takeoffRemainder > 0.0F;
			float part = Math.min(finishingTakeoff ? jojo_ripples$takeoffRemainder : 1.0F, rate - elapsed);
			float friction = motion.blockFriction();
			if (elapsed > 0.0F) {
				// Vanilla may inspect the supporting block when choosing the friction position.
				BlockPos support = self.getOnPos();
				var chunks = self.level().getChunkSource();
				if (chunks.getChunkNow(support.getX() >> 4, support.getZ() >> 4) != null) {
					BlockPos below = self.getBlockPosBelowThatAffectsMyMovement();
					var chunk = chunks.getChunkNow(below.getX() >> 4, below.getZ() >> 4);
					if (chunk != null) {
						friction = chunk.getBlockState(below).getFriction(self.level(), below, self);
					}
				}
				ForeignMotion.replaySet(self);
				velocity = self.getDeltaMovement();
				float speed = finishingTakeoff ? jojo_ripples$unfinishedTakeoffSpeed(self)
						: getFrictionInfluencedSpeed(friction) / jojo_ripples$dryInputMultiplier(self, rate);
				self.moveRelative(speed, motion.input());
				ForeignMotion.replayPush(self);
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
				if (ForeignMotion.holdsSet(self)) {
					// Set at each vanilla tick's start, the velocity carries the player that part of its way.
					velocity = velocity.multiply(part / sum, 1.0, part / sum);
				}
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
	private double jojo_ripples$fluidSurfaceAtFeet(LivingEntity self) {
		BlockPos feet = BlockPos.containing(self.getX(), self.getY(), self.getZ());
		var chunk = self.level().getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4);
		if (chunk == null) {
			return Double.NaN;
		}
		FluidState fluid = chunk.getFluidState(feet);
		double surface = feet.getY() + fluid.getHeight(self.level(), feet);
		if (fluid.isEmpty() || !(self.getY() < surface)) {
			return Double.NaN;
		}
		jojo_ripples$enteredDrag = fluid.is(FluidTags.LAVA) ? LAVA_DRAG : FLUID_VERTICAL_DRAG;
		return surface;
	}

	private float jojo_ripples$fluidDragRate() {
		return MotionTimeScale.fluidDragRate((LivingEntity) (Object) this, jojo_ripples$fluidMotionRate());
	}

	private float jojo_ripples$fluidMotionRate() {
		LivingEntity self = (LivingEntity) (Object) this;
		return self instanceof StandEntity stand && stand.hasOwnerTime() ? 1.0F
				: EntityTimeRates.motionStepRate(self);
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
		jojo_ripples$pushOfTheCurrent(entity, horizontalDrag, FLUID_VERTICAL_DRAG, rate);
	}

	// travel's push in lava
	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$lavaPushAtRate(LivingEntity entity, float speed, Vec3 input, Operation<Void> original) {
		float rate = jojo_ripples$fluidDragRate();
		original.call(entity, (float) (speed * MotionTimeScale.pushFactor(LAVA_DRAG, rate)), input);
		jojo_ripples$pushOfTheCurrent(entity, LAVA_DRAG,
				entity.getFluidHeight(FluidTags.LAVA) <= entity.getFluidJumpThreshold() ? FLUID_VERTICAL_DRAG : LAVA_DRAG, rate);
	}

	/**
	 * A field player's current, held from its base tick (PlayerTimeFlowCurrentMixin), goes with the push of its own
	 * stroke: r vanilla ticks of it, raised by the fluid's {@link MotionTimeScale#pushFactor} as the stroke is.
	 */
	private static void jojo_ripples$pushOfTheCurrent(LivingEntity entity, double horizontalDrag, double verticalDrag,
			float dragRate) {
		if (!(entity instanceof Player player)) {
			return;
		}
		TimeFlowPlayerActions.FluidCurrent held = (TimeFlowPlayerActions.FluidCurrent) player;
		held.jojo_ripples$setFluidCarry(MotionTimeScale.drag(horizontalDrag, dragRate) / horizontalDrag);
		Vec3 current = held.jojo_ripples$takeFluidCurrent();
		if (current.equals(Vec3.ZERO)) {
			return;
		}
		float rate = TimeFlowPlayerActions.motionRate(entity);
		double horizontal = rate * MotionTimeScale.pushFactor(horizontalDrag, dragRate);
		double vertical = rate * MotionTimeScale.pushFactor(verticalDrag, dragRate);
		entity.setDeltaMovement(entity.getDeltaMovement().add(current.x * horizontal, current.y * vertical,
				current.z * horizontal));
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
