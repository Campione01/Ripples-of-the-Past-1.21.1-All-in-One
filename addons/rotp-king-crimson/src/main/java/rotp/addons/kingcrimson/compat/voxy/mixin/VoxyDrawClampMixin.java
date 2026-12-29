package rotp.addons.kingcrimson.compat.voxy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.kingcrimson.compat.voxy.KcVoxyHooks;

/**
 * Some builds of Voxy draw at most half as much again as they drew in the last frames. An erase opens the culling at once, so the
 * ground over that bound would be missing until the count is read back. A Voxy without the bound needs nothing here.
 */
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.rendering.section.backend.mdic.MDICSectionRenderer", remap = false)
public abstract class VoxyDrawClampMixin {
    // A held list skipped command generation even if the scene opened culling this frame.
    @Inject(method = "onCommandListsHeld(Lme/cortex/voxy/client/core/rendering/section/backend/mdic/MDICViewport;)V", at = @At("HEAD"))
    private void rotpKcVoxy$held(CallbackInfo ci) {
        KcVoxyHooks.onListsHeld();
    }

    @Inject(method = "clampMaxDraws(II)I", at = @At("HEAD"), cancellable = true)
    private void rotpKcVoxy$drawAll(int lane, int bound, CallbackInfoReturnable<Integer> cir) {
        if (KcVoxyHooks.erasing()) {
            cir.setReturnValue(bound);
        }
    }

    // Counted in, an erase's many draws would pass for a bound that keeps failing, and Voxy would give it up for the session.
    @Inject(method = "onDrawCountsRead(III)V", at = @At("HEAD"), cancellable = true)
    private void rotpKcVoxy$leaveOut(int opaque, int translucent, int temporal, CallbackInfo ci) {
        if (KcVoxyHooks.erasing()) {
            ci.cancel();
        }
    }
}
