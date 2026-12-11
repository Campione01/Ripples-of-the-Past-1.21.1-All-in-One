package rotp.addons.tusk.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.IrisHandHook;
import rotp.addons.tusk.entity.TuskEntity;

/**
 * 0.8.0 OculusTuskHandsMixin: with a shader pack, Iris draws the first-person hands only while the camera is a player;
 * steering ACT4 by hand puts the camera on the Stand, so the user's hands (and their nails) would vanish.
 */
@Pseudo
@Mixin(targets = IrisHandHook.TARGET, remap = false)
public abstract class IrisTuskHandsMixin {
    @Redirect(method = IrisHandHook.SELECTOR, remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false, target = IrisHandHook.ANCHOR))
    private Entity rotp_t$handCamera(Camera camera) {
        Entity entity = camera.getEntity();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && entity instanceof TuskEntity stand && rotp_t$steeredAct4(stand, player)) {
            return player;
        }
        return entity;
    }

    @Unique
    private static boolean rotp_t$steeredAct4(TuskEntity stand, LocalPlayer player) {
        return stand.getAct() == TuskAddon.ACT_4 && stand.isManuallyControlled() && stand.isAlive()
                && stand.getUser() == player;
    }
}
