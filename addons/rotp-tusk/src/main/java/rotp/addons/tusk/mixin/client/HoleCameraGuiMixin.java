package rotp.addons.tusk.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tusk.client.hole.Act3HoleClient;

/** While the camera sits at a piloted hole, the hotbar and status bars stay the user's (0.8.0 HoleCameraGuiMixin). */
@Mixin(Gui.class)
public abstract class HoleCameraGuiMixin {
    @Inject(method = "getCameraPlayer", at = @At("HEAD"), cancellable = true)
    private void rotp_t$holeUserHud(CallbackInfoReturnable<Player> result) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (Act3HoleClient.controlling(player)) {
            result.setReturnValue(player);
        }
    }
}
