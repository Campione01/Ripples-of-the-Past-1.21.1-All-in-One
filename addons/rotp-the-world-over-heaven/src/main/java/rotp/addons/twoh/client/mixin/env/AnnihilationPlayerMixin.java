package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.player.AbstractClientPlayer;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;

/** Living erasure may have switched this player to spectator just before the one-shot snapshot. */
@Mixin(AbstractClientPlayer.class)
abstract class AnnihilationPlayerMixin {
    @Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
    private void twoh$captureFullPlayer(CallbackInfoReturnable<Boolean> ci) {
        if (EraseFx.capturing((AbstractClientPlayer) (Object) this)) {
            ci.setReturnValue(false);
        }
    }
}
