package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import rotp.core.client.util.functions.ClientUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.IrisExclusiveUniforms", remap = false)
public abstract class IrisEyePositionMixin {
	/**
	 * Shader packs place the light in a player's hand by how far the eyes are from the camera, in first person not at all: by
	 * the camera's partial tick (CameraEntityTickMixin), or that light would shake before a player held in stopped time.
	 */
	@ModifyArg(method = "getEyePosition()Lorg/joml/Vector3d;", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", remap = false),
			index = 0, remap = false, require = 1)
	private static float jojo_ripples$eyesOfTheCamera(float partialTick) {
		Entity entity = Minecraft.getInstance().getCameraEntity();
		return entity != null ? ClientUtil.ownPartialTick(entity, partialTick) : partialTick;
	}
}
