package rotp.addons.echoes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.echoes.state.EchoesDisc;
import rotp.core.powersystem.standpower.StandInstance;

@Mixin(value = StandInstance.class, remap = false)
abstract class StandInstanceMixin implements EchoesDisc.Snapshot {
    @Unique private int echoes$reached;

    public int echoes$reached() {
        return echoes$reached;
    }

    public void echoes$setReached(int act) {
        echoes$reached = act;
    }

    @Inject(method = "copy", at = @At("RETURN"))
    private void echoes$copy(CallbackInfoReturnable<StandInstance> cir) {
        if (echoes$reached > 0) ((EchoesDisc.Snapshot) cir.getReturnValue()).echoes$setReached(echoes$reached);
    }
}
