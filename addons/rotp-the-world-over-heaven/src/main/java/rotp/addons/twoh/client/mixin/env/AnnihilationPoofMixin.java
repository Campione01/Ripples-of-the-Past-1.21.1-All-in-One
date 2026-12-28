package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;

/** The death event, its sound and client removal still run. Only the marked body's terminal puff is redundant. */
@Mixin(LivingEntity.class)
abstract class AnnihilationPoofMixin {
    @Inject(method = "handleEntityEvent(B)V", at = @At("HEAD"), cancellable = true)
    private void twoh$skipAnnihilatedPoof(byte event, CallbackInfo ci) {
        LivingEntity body = (LivingEntity) (Object) this;
        if (body.level().isClientSide() && EraseFx.suppresses(body, event)) {
            ci.cancel();
        }
    }
}
