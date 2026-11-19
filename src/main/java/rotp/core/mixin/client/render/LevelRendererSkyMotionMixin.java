package rotp.core.mixin.client.render;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyMotions;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;

/**
 * ClientSkyMotions. With no provider each hook costs one empty-list check and changes nothing: the offset is 0, no
 * trail is asked for, and the star draw is passed on as it is.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkyMotionMixin {
	// local slot of renderClouds's "double d1 = (ticks + partialTick) * 0.03F" in 1.21.1 (javap: dstore 16)
	private static final int CLOUD_SCROLL_SLOT = 16;
	private static final double CLOUD_BLOCKS_PER_TICK = 0.03D;

	@Shadow private ClientLevel level;
	@Shadow private VertexBuffer starBuffer;

	@Unique private double jojo_ripples$cloudOffsetTicks;
	@Unique private float jojo_ripples$starTrailDegrees;

	@Inject(
			method = "renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;"
					+ "Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FDDD)V",
			at = @At("HEAD"))
	private void jojo_ripples$askCloudMotion(
			PoseStack poseStack,
			Matrix4f frustumMatrix,
			Matrix4f projectionMatrix,
			float partialTick,
			double cameraX,
			double cameraY,
			double cameraZ,
			CallbackInfo ci) {
		jojo_ripples$cloudOffsetTicks = ClientSkyMotions.cloudTimeOffsetTicks(level, partialTick);
	}

	@ModifyVariable(
			method = "renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;"
					+ "Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FDDD)V",
			at = @At("STORE"),
			index = CLOUD_SCROLL_SLOT)
	private double jojo_ripples$raceClouds(double scroll) {
		return scroll + jojo_ripples$cloudOffsetTicks * CLOUD_BLOCKS_PER_TICK;
	}

	@Inject(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At("HEAD"))
	private void jojo_ripples$askStarTrail(
			Matrix4f frustumMatrix,
			Matrix4f projectionMatrix,
			float partialTick,
			Camera camera,
			boolean foggy,
			Runnable skyFogSetup,
			CallbackInfo ci) {
		jojo_ripples$starTrailDegrees = ClientSkyMotions.starTrailDegrees(level, partialTick);
	}

	@WrapOperation(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;"
							+ "drawWithShader(Lorg/joml/Matrix4f;"
							+ "Lorg/joml/Matrix4f;"
							+ "Lnet/minecraft/client/renderer/ShaderInstance;)V"))
	private void jojo_ripples$drawStarTrails(
			VertexBuffer buffer,
			Matrix4f modelView,
			Matrix4f projection,
			ShaderInstance shader,
			Operation<Void> original) {
		float trail = jojo_ripples$starTrailDegrees;
		if (trail == 0.0F || buffer != starBuffer || ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
			original.call(buffer, modelView, projection, shader);
			return;
		}
		float[] turns = ClientSkyMotions.trailTurns(trail);
		float[] color = RenderSystem.getShaderColor().clone();
		try {
			for (int k = 0; k < turns.length; k++) {
				float alpha = ClientSkyMotions.trailAlpha(k, turns.length);
				RenderSystem.setShaderColor(color[0] * alpha, color[1] * alpha, color[2] * alpha, color[3] * alpha);
				original.call(buffer, k == 0 ? modelView : new Matrix4f(modelView).rotateX((float) Math.toRadians(turns[k])),
						projection, shader);
			}
		}
		finally {
			RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
		}
	}
}
