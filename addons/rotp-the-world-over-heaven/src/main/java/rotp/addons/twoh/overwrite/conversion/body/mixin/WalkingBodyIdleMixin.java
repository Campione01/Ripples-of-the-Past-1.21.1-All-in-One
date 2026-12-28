package rotp.addons.twoh.overwrite.conversion.body.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.core.network.s2c.TrAfkMenacingParticlePacket;

/** The core gives no signs of an idle player whom nobody sees, and nobody sees a player in a block. */
@Mixin(value = TrAfkMenacingParticlePacket.class, remap = false)
abstract class WalkingBodyIdleMixin {
    @Inject(method = "shouldSend", at = @At("HEAD"), cancellable = true)
    private static void twoh$givesNoSign(Player player, long idleMs, CallbackInfoReturnable<Boolean> result) {
        if (WalkingForms.of(player) != null) result.setReturnValue(false);
    }
}
