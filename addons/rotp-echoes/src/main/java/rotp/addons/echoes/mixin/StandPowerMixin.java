package rotp.addons.echoes.mixin;

import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.echoes.stand.EchoesStandType;
import rotp.addons.echoes.state.EchoesDisc;
import rotp.addons.echoes.state.EchoesForms;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@Mixin(value = StandPower.class, remap = false)
abstract class StandPowerMixin {
    @Inject(method = "getStandInstance", at = @At("RETURN"))
    private void echoes$snapshot(CallbackInfoReturnable<Optional<StandInstance>> cir) {
        StandInstance held = cir.getReturnValue().orElse(null);
        if (held != null && held.getStandType() instanceof EchoesStandType) {
            ((EchoesDisc.Snapshot) held).echoes$setReached(EchoesForms.reachedAct((StandPower) (Object) this));
        }
    }
}
