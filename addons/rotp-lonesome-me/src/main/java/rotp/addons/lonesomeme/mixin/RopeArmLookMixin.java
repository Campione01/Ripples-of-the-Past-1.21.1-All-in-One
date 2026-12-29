package rotp.addons.lonesomeme.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

@Mixin(LocalPlayer.class)
abstract class RopeArmLookMixin {
    // While the camera is another body the game does not tell the server where its player looks, and there the arm aims.
    @ModifyReturnValue(method = "isControlledCamera", at = @At("RETURN"))
    private boolean rotp_lonesomeme$looksThroughTheArm(boolean own) {
        return own || Minecraft.getInstance().getCameraEntity() instanceof RopeArmEntity arm
                && RopeArmEntity.getArmOf((LocalPlayer) (Object) this) == arm;
    }
}
