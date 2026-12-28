package rotp.addons.twoh.overwrite.past.mixin;

import java.util.Optional;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.past.PastOrigins;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.fate.FateRecorder;

/** Every ordinary change of a being's own Stand ends here, and nothing else is told of all of them. */
@Mixin(value = FateRecorder.class, remap = false)
abstract class PastStandMixin {
    @Inject(method = "standChanged", at = @At("HEAD"))
    private static void twoh$noteWhereItCameFrom(LivingEntity user, Optional<StandInstance> now, CallbackInfo ci) {
        PastOrigins.standChanged(user, now);
    }
}
