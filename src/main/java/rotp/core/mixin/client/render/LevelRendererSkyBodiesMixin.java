package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

import rotp.core.api.client.render.ClientSkyBodies;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LevelRenderer;

/**
 * ClientSkyBodies, around the draws of the sun and of the moon. Applied before Iris's own wraps of the same two, so that it lies inside
 * them: a body the running pack turns off is not asked about.
 */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class LevelRendererSkyBodiesMixin {
	@WrapOperation(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/vertex/BufferUploader;"
							+ "drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"),
			slice = @Slice(
					from = @At(
							value = "FIELD",
							target = "Lnet/minecraft/client/renderer/LevelRenderer;"
									+ "SUN_LOCATION:Lnet/minecraft/resources/ResourceLocation;"),
					to = @At(
							value = "FIELD",
							target = "Lnet/minecraft/client/renderer/LevelRenderer;"
									+ "MOON_LOCATION:Lnet/minecraft/resources/ResourceLocation;")))
	private void jojo_ripples$paintSun(MeshData mesh, Operation<Void> original, @Local PoseStack poseStack) {
		jojo_ripples$paint(ClientSkyBodies.Body.SUN, mesh, original, poseStack);
	}

	@WrapOperation(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/vertex/BufferUploader;"
							+ "drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"),
			slice = @Slice(
					from = @At(
							value = "FIELD",
							target = "Lnet/minecraft/client/renderer/LevelRenderer;"
									+ "MOON_LOCATION:Lnet/minecraft/resources/ResourceLocation;")))
	private void jojo_ripples$paintMoon(MeshData mesh, Operation<Void> original, @Local PoseStack poseStack) {
		jojo_ripples$paint(ClientSkyBodies.Body.MOON, mesh, original, poseStack);
	}

	@Unique
	private static void jojo_ripples$paint(ClientSkyBodies.Body body, MeshData mesh, Operation<Void> original, PoseStack poseStack) {
		if (!ClientSkyBodies.hasPainters()) {
			original.call(mesh);
			return;
		}
		boolean[] isUsed = new boolean[1];
		ClientSkyBodies.paint(body, poseStack.last().pose(), () -> {
			isUsed[0] = true;
			original.call(mesh);
		});
		if (!isUsed[0]) {
			mesh.close();
		}
	}
}
