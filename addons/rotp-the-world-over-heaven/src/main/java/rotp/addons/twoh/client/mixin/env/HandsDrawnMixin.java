package rotp.addons.twoh.client.mixin.env;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFx;

/**
 * The realistic light on the player's own hands comes after them, and Minecraft draws them after the last level stage.
 * Before the water, fire or block that lies over one's eyes: with those in the depth it would light the whole picture.
 */
@Mixin(GameRenderer.class)
abstract class HandsDrawnMixin {
    @Inject(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;renderScreenEffect("
                    + "Lnet/minecraft/client/Minecraft;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void twoh$handsDrawn(Camera camera, float partialTick, Matrix4f projectionMatrix, CallbackInfo info) {
        RealFx.afterHands();
    }
}
