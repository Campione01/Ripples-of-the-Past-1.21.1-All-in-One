package rotp.addons.rokakaka.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import rotp.addons.rokakaka.HeartOverlay;

/** Hands the vanilla heart row to HeartOverlay: the row's numbers first, each container's place, then the stone. */
@Mixin(Gui.class)
public abstract class GuiHeartsMixin {
    @Inject(method = "renderHearts", at = @At("HEAD"))
    private void rotp_rokakaka$beginHearts(GuiGraphics graphics, Player player, int x, int y, int height,
            int offsetHeartIndex, float maxHealth, int currentHealth, int displayHealth, int absorptionAmount,
            boolean renderHighlight, CallbackInfo ci) {
        HeartOverlay.begin(player, maxHealth, currentHealth, absorptionAmount);
    }

    @Inject(method = "renderHearts", at = @At("RETURN"))
    private void rotp_rokakaka$endHearts(GuiGraphics graphics, Player player, int x, int y, int height,
            int offsetHeartIndex, float maxHealth, int currentHealth, int displayHealth, int absorptionAmount,
            boolean renderHighlight, CallbackInfo ci) {
        HeartOverlay.end(graphics);
    }

    @Inject(method = "renderHeart", at = @At("HEAD"))
    private void rotp_rokakaka$heartPlace(GuiGraphics graphics, Gui.HeartType type, int x, int y, boolean hardcore,
            boolean halfHeart, boolean blinking, CallbackInfo ci) {
        if (type == Gui.HeartType.CONTAINER) HeartOverlay.container(x, y);
    }
}
