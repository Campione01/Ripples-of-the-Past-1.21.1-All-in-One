package rotp.addons.twoh.client.iris.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.client.realm.HeavenSeamlessClient;
import rotp.addons.twoh.compat.TwohIrisHooks;

/** Keep pipelines only for a seamless realm move and notify Sodium of the reload. */
@Pseudo
@Mixin(targets = TwohIrisHooks.PIPELINE_CLASS, remap = false)
public abstract class HeavenIrisKeepMixin {
    @Shadow(remap = false)
    private int versionCounterForSodiumShaderReload;

    @Inject(method = TwohIrisHooks.DESTROY_TARGET, at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void rotpTwoh$keepThroughRealmMove(CallbackInfo ci) {
        if (HeavenSeamlessClient.keepsShaderPipelines()) {
            versionCounterForSodiumShaderReload++;
            ci.cancel();
        }
    }
}
