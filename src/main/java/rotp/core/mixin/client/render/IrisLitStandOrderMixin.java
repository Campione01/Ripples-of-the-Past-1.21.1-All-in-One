package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.client.rendertype.ShaderLitOrder;

/**
 * Iris's entity flush and Accelerated Rendering's opaque entities share one injection point before translucent terrain, and
 * Iris then calls beginHand before the hand and the deferred passes: the pack-lit Stand bodies are drawn at its head. Without
 * these hooks the bodies are drawn at the flush, as before.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class IrisLitStandOrderMixin {
	@Inject(method = "beginLevelRendering()V", at = @At("HEAD"), remap = false, require = 0)
	private void jojo_ripples$openLitStandQueue(CallbackInfo callback) {
		ShaderLitOrder.onIrisLevelBegins();
	}

	@Inject(method = "beginHand()V", at = @At("HEAD"), remap = false, require = 0)
	private void jojo_ripples$drawLitStandsAfterAcceleratedEntities(CallbackInfo callback) {
		ShaderLitOrder.onIrisHandBegins();
	}
}
