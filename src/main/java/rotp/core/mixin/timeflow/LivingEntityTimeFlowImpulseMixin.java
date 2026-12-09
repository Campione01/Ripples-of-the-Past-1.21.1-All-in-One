package rotp.core.mixin.timeflow;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A field player's vertical velocity is in world units (TimeFlowPlayerActions.verticalInMotionUnits). A hit's lift off
 * the ground and the Riptide spin are vanilla's in the player's own time.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityTimeFlowImpulseMixin {
	@Shadow protected int autoSpinAttackTicks;
	@Unique private double jojo_ripples$spinFraction;

	@WrapOperation(method = "knockback", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"), require = 1)
	private void jojo_ripples$knockUpAtRate(LivingEntity self, double x, double y, double z, Operation<Void> original,
			@Local(argsOnly = true, ordinal = 0) double strength, @Local(ordinal = 0) Vec3 before) {
		if (self instanceof Player && self.onGround() && TimeFlowPlayerActions.motionRate(self) != 1.0F) {
			double rest = TimeFlowPlayerActions.verticalInVanillaUnits(self, before.y);
			y = TimeFlowPlayerActions.verticalInMotionUnits(self, Math.min(0.4, rest / 2.0 + strength));
		}
		original.call(self, x, y, z);
	}

	@Inject(method = "aiStep", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0, shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/entity/LivingEntity;autoSpinAttackTicks:I"), require = 1)
	private void jojo_ripples$spinAtRate(CallbackInfo ci) {
		float rate = (Object) this instanceof Player player ? TimeFlowPlayerActions.motionRate(player) : 1.0F;
		if (rate == 1.0F) {
			jojo_ripples$spinFraction = 0.0;
			return;
		}
		double elapsed = jojo_ripples$spinFraction + rate;
		int steps = (int) elapsed;
		jojo_ripples$spinFraction = elapsed - steps;
		autoSpinAttackTicks = Math.max(0, autoSpinAttackTicks + 1 - steps);
	}
}
