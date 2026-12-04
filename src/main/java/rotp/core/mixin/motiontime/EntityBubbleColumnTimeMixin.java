package rotp.core.mixin.motiontime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.time.MotionTimeScale;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * EntityTimeRates' MOTION rate r on a bubble column's push, the way the attributes scale walking: the speed caps and the
 * per-tick pushes times r, the water's drag per tick kept, so the entity rises or sinks r times as fast. A column holds
 * a being at its cap, which a drag of r vanilla ticks would not keep, so a being in one keeps the water's drag per tick
 * (MotionTimeScale.BubbleColumnTouch). At r = 1 every value is vanilla.
 */
@Mixin(Entity.class)
public abstract class EntityBubbleColumnTimeMixin implements MotionTimeScale.BubbleColumnTouch {
	private static final double INSIDE_UPWARD_CAP = 0.7;
	private static final double WATER_VERTICAL_DRAG = (double) 0.8F;

	@Unique private int jojo_ripples$bubbleColumnTick = Integer.MIN_VALUE;

	private float jojo_ripples$motionRate() {
		Entity self = (Entity) (Object) this;
		return self instanceof StandEntity stand && stand.hasOwnerTime() ? 1.0F
				: EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, self);
	}

	@Inject(method = "onInsideBubbleColumn", at = @At("HEAD"))
	private void jojo_ripples$noteBubbleColumn(boolean downwards, CallbackInfo ci) {
		jojo_ripples$bubbleColumnTick = ((Entity) (Object) this).tickCount;
	}

	@Override
	public boolean jojo_ripples$inBubbleColumn() {
		// this tick's or the one before: the push comes within the move, the kick up before it
		return (long) ((Entity) (Object) this).tickCount - jojo_ripples$bubbleColumnTick <= 1L;
	}

	@ModifyConstant(method = "onAboveBubbleCol", constant = { @Constant(doubleValue = -0.9), @Constant(doubleValue = 1.8) })
	private double jojo_ripples$aboveColumnCap(double cap) {
		return cap * jojo_ripples$motionRate();
	}

	@ModifyConstant(method = "onAboveBubbleCol", constant = { @Constant(doubleValue = 0.03), @Constant(doubleValue = 0.1) })
	private double jojo_ripples$aboveColumnPush(double push) {
		return push * jojo_ripples$motionRate();
	}

	@ModifyConstant(method = "onInsideBubbleColumn", constant = {
			@Constant(doubleValue = -0.3), @Constant(doubleValue = INSIDE_UPWARD_CAP) })
	private double jojo_ripples$insideColumnCap(double cap) {
		return cap * jojo_ripples$motionRate();
	}

	@ModifyConstant(method = "onInsideBubbleColumn", constant = @Constant(doubleValue = 0.03))
	private double jojo_ripples$insideColumnPush(double push) {
		return push * jojo_ripples$motionRate();
	}

	@ModifyConstant(method = "onInsideBubbleColumn", constant = @Constant(doubleValue = 0.06))
	private double jojo_ripples$insideColumnLift(double push) {
		float rate = jojo_ripples$motionRate();
		Entity self = (Entity) (Object) this;
		if (rate < 1.0F && self instanceof Player player && player.getBbHeight() > 1.0F) {
			// A standing player at vanilla speed rises far enough to overlap a third bubble block and reach the cap.
			// Slow movement can keep it in two. Their pushes must replace the water's one tick of drag and sinking.
			double sink = player.isSprinting() ? 0.0 : player.getGravity() / (16.0 * rate * rate);
			double requiredPush = ((1.0 - WATER_VERTICAL_DRAG) * INSIDE_UPWARD_CAP + sink) / 2.0;
			push = Math.max(push, requiredPush);
		}
		return push * rate;
	}
}
