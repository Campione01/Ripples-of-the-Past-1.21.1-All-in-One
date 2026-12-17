package rotp.core.mixin.timeflow;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(Player.class)
public abstract class PlayerTimeFlowAttackMixin extends LivingEntity {
	@Unique private double jojo_ripples$attackFraction;

	protected PlayerTimeFlowAttackMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Inject(method = "attack", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$denyAttackInPersonalStop(CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(this) || TimeStopRestrictions.isHeldByAbsoluteStop(this)) ci.cancel();
	}

	@WrapOperation(method = "attack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
	private void jojo_ripples$keepServerKnockbackInPersonalStop(Entity target, Vec3 previous, Operation<Void> original) {
		if (!EntityTimeRates.isPersonallyFrozen(target)) original.call(target, previous);
	}

	@Inject(method = "tick", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/entity/player/Player;attackStrengthTicker:I"))
	private void jojo_ripples$advanceFieldAttackCooldown(CallbackInfo ci) {
		float rate = TimeFlowPlayerActions.actionRate((Player) (Object) this);
		if (rate != 1.0F) {
			double elapsed = jojo_ripples$attackFraction + rate;
			int steps = (int) elapsed;
			attackStrengthTicker += steps - 1;
			jojo_ripples$attackFraction = elapsed - steps;
		}
	}

	@Inject(method = "resetAttackStrengthTicker", at = @At("HEAD"))
	private void jojo_ripples$resetFieldAttackCooldown(CallbackInfo ci) {
		jojo_ripples$attackFraction = 0.0;
	}

	@ModifyVariable(method = "getAttackStrengthScale", at = @At("HEAD"), argsOnly = true)
	private float jojo_ripples$adjustFieldAttackInterpolation(float adjustment) {
		float rate = TimeFlowPlayerActions.actionRate((Player) (Object) this);
		return (float) (adjustment * rate + jojo_ripples$attackFraction);
	}
}
