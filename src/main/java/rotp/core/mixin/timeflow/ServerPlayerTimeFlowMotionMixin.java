package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTimeFlowMotionMixin implements TimeFlowPlayerActions.ReportedMotion {
	@Unique private float jojo_ripples$motionRate = 1.0F;
	@Unique private float jojo_ripples$personalRate = 1.0F;
	@Unique private double jojo_ripples$baseGravity;
	@Unique private double jojo_ripples$baseJumpPower;
	@Unique private float jojo_ripples$reportedRate = 1.0F;

	@Inject(method = "setKnownMovement", at = @At("HEAD"))
	private void jojo_ripples$sampleReportedRate(Vec3 movement, CallbackInfo ci) {
		jojo_ripples$reportedRate = TimeFlowPlayerActions.motionRate((ServerPlayer) (Object) this);
	}

	@Override
	public float jojo_ripples$reportedMotionRate() {
		return jojo_ripples$reportedRate;
	}

	@Inject(method = "doTick", at = @At("HEAD"))
	private void jojo_ripples$updateFieldMotion(CallbackInfo ci) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		float rate = TimeFlowPlayerActions.motionRate(player);
		float personal = EntityTimeRates.personalRate(player);
		if (rate == 1.0F && jojo_ripples$motionRate == 1.0F && personal == 1.0F && jojo_ripples$personalRate == 1.0F) {
			return;
		}
		double gravity = player.getAttributeBaseValue(Attributes.GRAVITY);
		double jumpPower = player.getAttributeBaseValue(Attributes.JUMP_STRENGTH);
		if (rate != jojo_ripples$motionRate || personal != jojo_ripples$personalRate
				|| gravity != jojo_ripples$baseGravity || jumpPower != jojo_ripples$baseJumpPower) {
			TimeFlowPlayerActions.updateMotionAttributes(player, rate);
			jojo_ripples$motionRate = rate;
			jojo_ripples$personalRate = personal;
			jojo_ripples$baseGravity = gravity;
			jojo_ripples$baseJumpPower = jumpPower;
		}
	}
}
