package rotp.addons.tusk.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tusk.client.hole.Act3HoleClient;

/**
 * The user keeps sending his position and look while the camera is at a piloted hole; vanilla stops when the camera
 * entity is not the player (0.8.0 HolePlayerPhysicsMixin).
 */
@Mixin(LocalPlayer.class)
public abstract class HolePlayerPhysicsMixin {
    @Inject(method = "isControlledCamera", at = @At("HEAD"), cancellable = true)
    private void rotp_t$holeUserPhysics(CallbackInfoReturnable<Boolean> result) {
        if (Act3HoleClient.controlling((LocalPlayer) (Object) this)) {
            result.setReturnValue(true);
        }
    }
}
