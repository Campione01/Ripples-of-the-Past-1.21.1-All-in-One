package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;

import rotp.core.client.util.functions.ClientUtil;

@Mixin(Camera.class)
public abstract class CameraEntityTickMixin {
	/**
	 * The view goes with the being it looks out of (a player, a steered Stand, the soul of a dead one) by the partial tick that
	 * being is drawn with: it stands still in stopped time and goes once through each tick of a slow time field. By the frame's
	 * it would run through the being's last step anew with every tick of the client.
	 */
	@ModifyVariable(method = "setup", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private float jojo_ripples$goWithTheEntity(float partialTick, @Local(argsOnly = true) Entity entity,
			@Share("framePartialTick") LocalFloatRef framePartialTick) {
		framePartialTick.set(partialTick);
		return ClientUtil.ownPartialTick(entity, partialTick);
	}

	/** Those who shake or turn the view count the client's ticks, which a held being does not stop. */
	@ModifyArg(method = "setup", at = @At(value = "INVOKE",
			target = "Lnet/neoforged/neoforge/client/event/ViewportEvent$ComputeCameraAngles;"
					+ "<init>(Lnet/minecraft/client/Camera;DFFF)V"), index = 1, require = 1)
	private double jojo_ripples$shakeWithTheFrames(double partialTick,
			@Share("framePartialTick") LocalFloatRef framePartialTick) {
		return framePartialTick.get();
	}

	/** So does the height of the eyes, which sinks and rises in {@code Camera.tick}. */
	@ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"), index = 0, require = 1)
	private float jojo_ripples$sinkWithTheFrames(float partialTick,
			@Share("framePartialTick") LocalFloatRef framePartialTick) {
		return framePartialTick.get();
	}
}
