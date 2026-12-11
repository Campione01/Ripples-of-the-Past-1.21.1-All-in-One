package rotp.addons.tusk.mixin.client;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.client.hole.HoleMarkPreview;

/** The outline colours: orange for the mark candidate, gold for the recall target (0.8.0 HoleRecallColorMixin). */
@Mixin(value = Entity.class, priority = 1100)
public abstract class HoleRecallColorMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void rotp_t$recallColor(CallbackInfoReturnable<Integer> result) {
        Entity entity = (Entity) (Object) this;
        if (!entity.level().isClientSide()) {
            return;
        }
        if (HoleMarkPreview.selected(entity)) {
            result.setReturnValue(HoleMarkPreview.COLOR);
        } else if (Act3HoleClient.recallSelected(entity)) {
            result.setReturnValue(HoleMarkPreview.RECALL_COLOR);
        }
    }
}
