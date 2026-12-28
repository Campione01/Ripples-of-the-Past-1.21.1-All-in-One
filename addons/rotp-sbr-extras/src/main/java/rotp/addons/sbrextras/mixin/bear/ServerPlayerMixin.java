package rotp.addons.sbrextras.mixin.bear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.bear.BearRest;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Inject(method = "startSleeping", at = @At("TAIL"))
    private void rotp_sbr_extras$bearRest(BlockPos pos, CallbackInfo ci) {
        BearRest.onStartSleeping((ServerPlayer) (Object) this);
    }
}
