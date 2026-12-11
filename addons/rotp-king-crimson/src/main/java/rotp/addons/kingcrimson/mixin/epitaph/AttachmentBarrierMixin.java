package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;

/**
 * Data attached to the level, a chunk, a block entity or a real entity that room code writes cannot be undone: it is
 * counted, so that it shows.
 */
@Mixin(value = AttachmentHolder.class, remap = false, priority = 900)
public abstract class AttachmentBarrierMixin {
    @Inject(method = "setData", at = @At("HEAD"))
    private void kingCrimson$roomSetData(AttachmentType<?> type, Object data, CallbackInfoReturnable<Object> cir) {
        if (EpitaphSandbox.depth == 0) {
            return;
        }
        if (EpitaphSandbox.sealed()) {
            EpitaphSandbox.attached(this, type, "set");
        }
    }

    @Inject(method = "removeData", at = @At("HEAD"))
    private void kingCrimson$roomRemoveData(AttachmentType<?> type, CallbackInfoReturnable<Object> cir) {
        if (EpitaphSandbox.depth == 0) {
            return;
        }
        if (EpitaphSandbox.sealed()) {
            EpitaphSandbox.attached(this, type, "removed");
        }
    }
}
