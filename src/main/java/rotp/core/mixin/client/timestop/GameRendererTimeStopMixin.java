package rotp.core.mixin.client.timestop;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;

import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.util.functions.ClientUtil;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;

/** What goes with the view out of a held or slowed being goes by the camera's partial tick (CameraEntityTickMixin), not by the frame's. */
@Mixin(GameRenderer.class)
public class GameRendererTimeStopMixin {
	@Shadow @Final private Camera mainCamera;

	/** The world is tilted by the camera's already; the game and Iris give the frame's for the hands. */
	@ModifyVariable(method = "bobHurt", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float jojo_ripples$freezeHurtCameraPartialTick(float partialTick) {
		return ClientTimeStopHandler.shouldFreezeHurtCamera(Minecraft.getInstance().getCameraEntity()) ? 1.0F
				: mainCamera.getPartialTickTime();
	}

	@ModifyVariable(method = "bobView", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private float jojo_ripples$walkWithTheCamera(float partialTick) {
		return mainCamera.getPartialTickTime();
	}

	/** The crosshair's ray, from the eyes the view is seen with. */
	@ModifyVariable(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
			at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private float jojo_ripples$pickWithTheCamera(float partialTick, @Local(argsOnly = true) Entity entity) {
		return ClientUtil.ownPartialTick(entity, partialTick);
	}
}
