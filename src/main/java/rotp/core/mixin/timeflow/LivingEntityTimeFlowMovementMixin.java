package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;

import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A field player's travel on the paths no attribute scales. Both sides run it from {@link TimeFlowPlayerActions}: the
 * server for its own reference of the motion, a client for the player it moves.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityTimeFlowMovementMixin {
	// The water movement efficiency blend uses walking speed, then SWIM_SPEED scales the whole blend.
	@ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getSpeed()F"))
	private float jojo_ripples$unscaleWaterSpeedBlend(float speed) {
		return speed / TimeFlowPlayerActions.appliedMovementMultiplier((LivingEntity) (Object) this);
	}

	@WrapOperation(method = "travel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"))
	private void jojo_ripples$scaleLavaPropulsion(LivingEntity entity, float speed, Vec3 input, Operation<Void> original) {
		original.call(entity, speed * TimeFlowPlayerActions.motionRate(entity), input);
	}

	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;jumpInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V"))
	private void jojo_ripples$scaleLavaJump(LivingEntity entity, FluidType fluid, Operation<Void> original) {
		float rate = TimeFlowPlayerActions.motionRate(entity);
		if (rate == 1.0F || fluid != NeoForgeMod.LAVA_TYPE.value()) {
			original.call(entity, fluid);
			return;
		}
		// NeoForge's default fluid kick already reads SWIM_SPEED in water.
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(entity)) {
			double before = entity.getDeltaMovement().y;
			original.call(entity, fluid);
			Vec3 after = entity.getDeltaMovement();
			entity.setDeltaMovement(after.x, before + (after.y - before) * rate, after.z);
		}
	}

	@ModifyExpressionValue(method = "getFrictionInfluencedSpeed", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getFlyingSpeed()F"))
	private float jojo_ripples$scaleAirControl(float speed) {
		return (Object) this instanceof Player player && !player.getAbilities().flying
				? speed * TimeFlowPlayerActions.motionRate(player) : speed;
	}

	@ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getGravity()D"))
	private double jojo_ripples$scaleSinkingInStuckBlocks(double gravity) {
		LivingEntity entity = (LivingEntity) (Object) this;
		float rate = TimeFlowPlayerActions.motionRate(entity);
		if (rate != 1.0F) {
			BlockState inBlock = entity.getInBlockState();
			if (inBlock.is(Blocks.COBWEB)
					|| inBlock.is(Blocks.POWDER_SNOW) && !PowderSnowBlock.canEntityWalkOnPowderSnow(entity)) {
				// A stuck block clears motion each move, so the next tick's sink needs one scaled gravity step.
				return gravity * MotionTimeScale.AIR_DRAG / (rate * MotionTimeScale.airDrag(rate));
			}
		}
		return gravity;
	}
}
