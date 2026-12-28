package rotp.addons.twentiethcenturyboy.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;

@Mixin(LivingEntity.class)
abstract class BodyMixin {
    @Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
    private void rotp20cb$brace(CallbackInfoReturnable<Boolean> cir) {
        if (TwentiethCenturyBoyAddon.movementLocked((LivingEntity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }
}
