package rotp.core.mixin.client.standshader;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.OpaqueScene;
import rotp.core.client.shader.ModShaders;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;

// The call site, not the method: Sodium replaces renderSectionLayer's body. Iris flushes its buffered entities at the
// "translucent" profiler section just before this call, so the Stand queue is complete here with and without a pack.
@Mixin(LevelRenderer.class)
public abstract class StandTranslucencyLevelRendererMixin {
	@WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"),
			require = 1)
	private void jojo_ripples$standsBeforeTranslucentTerrain(LevelRenderer levelRenderer, RenderType renderType,
			double x, double y, double z, Matrix4f frustumMatrix, Matrix4f projectionMatrix, Operation<Void> original) {
		if (renderType == RenderType.translucent()) {
			OpaqueScene.beforeTranslucents();
			ModShaders shaders = ModShaders.getInstance();
			if (shaders != null && shaders.standTranslucencyFramebuffer != null) {
				shaders.standTranslucencyFramebuffer.beforeTranslucentTerrain();
			}
			// After the Stands: an aura is tested against the depth they now hold.
			EntityMaskPostEffect.beforeTranslucentTerrain(levelRenderer, projectionMatrix);
		}
		original.call(levelRenderer, renderType, x, y, z, frustumMatrix, projectionMatrix);
	}
}
