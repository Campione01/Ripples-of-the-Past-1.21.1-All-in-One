package rotp.addons.tusk.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.client.hole.HoleMarkPreview;
import rotp.addons.tusk.entity.NailHoleEntity;

/** The selected hole, the recall target and the mark candidate are outlined (0.8.0 HoleSelectionMixin). */
@Mixin(Minecraft.class)
public abstract class HoleSelectionMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void rotp_t$selectedHole(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (HoleMarkPreview.selected(entity) || Act3HoleClient.recallSelected(entity)
                || entity instanceof NailHoleEntity hole && Act3HoleClient.selected(hole)) {
            result.setReturnValue(true);
        }
    }
}
