package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.util.thread.BlockableEventLoop;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;

/** A task room code defers to the server runs after the room, on the real world: it is counted, so that it shows. */
@Mixin(value = BlockableEventLoop.class, priority = 900)
public abstract class TaskBarrierMixin {
    @Inject(method = "tell", at = @At("HEAD"))
    private void kingCrimson$roomTell(Runnable task, CallbackInfo ci) {
        if (EpitaphSandbox.depth == 0) {
            return;
        }
        if (EpitaphSandbox.sealed()) {
            EpitaphSandbox.deferred(this);
        }
    }
}
