package rotp.addons.anubis.mixin.client;

import net.minecraft.client.model.EntityModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.client.render.RestingArm;
import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityrender.stand.StandEntityRenderState;

/** The core poses every Stand's model anew once its body is drawn, afterimages or none, and only then draws what it holds. */
@Mixin(BarrageSwings.class)
abstract class BarrageSwingsMixin {
    @Inject(method = "restoreModelAfterBarrage", at = @At("TAIL"))
    private static void anubis$putArmBack(EntityModel<?> model, StandEntityRenderState drawn, CallbackInfo ci) {
        RestingArm.putBack(model);
    }
}
