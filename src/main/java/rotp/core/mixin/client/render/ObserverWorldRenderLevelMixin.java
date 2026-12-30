package rotp.core.mixin.client.render;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicies.FrameScope;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider.Context;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider.Pass;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleOptions;

@Mixin(LevelRenderer.class)
public abstract class ObserverWorldRenderLevelMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow @Nullable private ClientLevel level;

	@WrapMethod(method = "renderLevel")
	private void jojo_ripples$withObserverWorldRenderPolicy(
			DeltaTracker deltaTracker,
			boolean renderBlockOutline,
			Camera camera,
			GameRenderer gameRenderer,
			LightTexture lightTexture,
			Matrix4f frustumMatrix,
			Matrix4f projectionMatrix,
			Operation<Void> original) {
		ClientLevel renderLevel = level;
		Context context = renderLevel != null
				? new Context(
						renderLevel,
						minecraft.player,
						camera.getEntity(),
						camera,
						renderLevel.getGameTime(),
						deltaTracker
								.getGameTimeDeltaPartialTick(false))
				: null;
		try (FrameScope ignored =
				ObserverWorldRenderPolicies.beginFrame(context)) {
			original.call(
					deltaTracker,
					renderBlockOutline,
					camera,
					gameRenderer,
					lightTexture,
					frustumMatrix,
					projectionMatrix);
		}
	}

	@Inject(
			method = "renderSectionLayer",
			at = @At("HEAD"),
			cancellable = true)
	private void jojo_ripples$suppressTerrain(
			RenderType renderType,
			double cameraX,
			double cameraY,
			double cameraZ,
			Matrix4f frustumMatrix,
			Matrix4f projectionMatrix,
			CallbackInfo ci) {
		if (ObserverWorldRenderPolicies.suppresses(Pass.TERRAIN)) {
			ci.cancel();
		}
	}

	// Before another mod's own rain, drawn at this HEAD and then cancelled (Dynamic Surroundings).
	@Inject(
			method = "renderSnowAndRain",
			at = @At("HEAD"),
			cancellable = true,
			order = -1)
	private void jojo_ripples$suppressWeather(
			LightTexture lightTexture,
			float partialTick,
			double cameraX,
			double cameraY,
			double cameraZ,
			CallbackInfo ci) {
		if (ObserverWorldRenderPolicies.suppresses(Pass.WEATHER)) {
			ci.cancel();
		}
	}

	// The drops that burst on the ground are particles, made on the tick; the rain's sound stays.
	@WrapWithCondition(
			method = "tickRain",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle("
							+ "Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
	private boolean jojo_ripples$suppressRainSplash(
			ClientLevel rainedOn,
			ParticleOptions particle,
			double x,
			double y,
			double z,
			double xSpeed,
			double ySpeed,
			double zSpeed) {
		return !ObserverWorldRenderPolicies.suppressedInLastFrame(Pass.WEATHER);
	}
}
