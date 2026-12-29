package rotp.addons.kingcrimson.compat.voxy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.kingcrimson.compat.voxy.KcVoxyFar;
import rotp.addons.kingcrimson.compat.voxy.KcVoxyShaderPatch;
import rotp.core.api.client.render.ClientRenderCompatibility;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.gl.shader.ShaderLoader", remap = false)
public abstract class VoxyShaderLoaderMixin {
    @Inject(method = "parse(Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), cancellable = true)
    private static void rotpKcVoxy$patch(String id, CallbackInfoReturnable<String> cir) {
        if (!KcVoxyShaderPatch.hasParser()) {
            KcVoxyFar.bindShaderParser();
        }
        String original = cir.getReturnValue();
        String patched = KcVoxyShaderPatch.onParse(id, original, () -> ClientRenderCompatibility.snapshot().irisShaderPackInUse());
        if (patched != original) {
            cir.setReturnValue(patched);
        }
    }
}
