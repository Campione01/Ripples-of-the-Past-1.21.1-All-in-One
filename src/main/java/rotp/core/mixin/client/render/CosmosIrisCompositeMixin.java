package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.client.cosmos.CosmosCompositeHooks;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class CosmosIrisCompositeMixin {
    @Inject(method = "finalizeLevelRendering()V", at = @At("HEAD"), remap = false, require = 1)
    private void jojo_ripples$beforeCosmosComposites(CallbackInfo callback) {
        CosmosCompositeHooks.beforeComposites();
    }
}
