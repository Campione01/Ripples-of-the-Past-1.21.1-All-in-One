package rotp.core.mixin.motiontime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.MotionTimeScale;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

@Mixin(Player.class)
public abstract class PlayerSwimMotionTimeMixin {
	@WrapOperation(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 jojo_ripples$swimTowardSlowedPitchSpeed(Vec3 motion, double x, double y, double z,
			Operation<Vec3> original, @Local(ordinal = 0) double lookY, @Local(ordinal = 1) double gain) {
		Player player = (Player) (Object) this;
		float rate = EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, player);
		boolean scalePitch = rate < 1.0F
				|| rate > 1.0F && EntityTimeRates.fieldRate(EntityTimeRates.Channel.MOTION, player) == rate;
		if (!scalePitch) {
			return original.call(motion, x, y, z);
		}
		if (MotionTimeScale.fluidDragRate(player, rate) != rate) {
			// In a bubble column the water's drag stays per tick: the pull too.
			return original.call(motion, x, (rate * lookY - motion.y) * gain, z);
		}
		// The water's drag of r vanilla ticks follows (LivingEntityFluidTimeMixin): r ticks of the pull, toward the height
		// that keeps r times vanilla's steady speed.
		// Vanilla's sink in water, gravity / 16 a tick, in its own units: none while sprinting.
		double sink = player.isSprinting() ? 0.0 : player.getGravity() / ((double) rate * rate) / 16.0;
		double target = MotionTimeScale.pitchTarget(lookY, gain, (double) 0.8F, sink, rate);
		return original.call(motion, x, (target - motion.y) * MotionTimeScale.pitchGain(gain, rate), z);
	}
}
