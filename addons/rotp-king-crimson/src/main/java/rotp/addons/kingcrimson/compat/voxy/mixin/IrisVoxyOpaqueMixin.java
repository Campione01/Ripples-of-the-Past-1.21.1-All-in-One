package rotp.addons.kingcrimson.compat.voxy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.kingcrimson.compat.voxy.KcVoxyHooks;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.IrisVoxyRenderPipeline", remap = false)
public abstract class IrisVoxyOpaqueMixin {
    // Both paths have repaired the opaque depth and copied it to the translucent target without rebinding it.
    @Inject(method = "postOpaquePreTranslucent(Lme/cortex/voxy/client/core/rendering/Viewport;I)V", at = @At("RETURN"))
    private void rotpKcVoxy$opaqueReady(@Coerce Object viewport, int source, CallbackInfo ci) {
        KcVoxyHooks.opaqueReady(this, source);
    }
}
