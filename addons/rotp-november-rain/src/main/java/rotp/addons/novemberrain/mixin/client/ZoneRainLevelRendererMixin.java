package rotp.addons.novemberrain.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import rotp.addons.novemberrain.client.rainfx.ZoneRainRenderer;

/**
 * November Rain's zone rain inside the weather pass: at its start, so a shader pack's weather program (switched on
 * around the call) draws it; after core's observer suppression (order -1) and before another weather mod's own HEAD
 * handler (default order) that draws its rain and cancels.
 */
@Mixin(LevelRenderer.class)
public abstract class ZoneRainLevelRendererMixin {
    @Inject(method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V", at = @At("HEAD"), order = 500, require = 0)
    private void rotp_november_rain$zoneRain(LightTexture lightTexture, float partialTick, double camX, double camY,
            double camZ, CallbackInfo ci) {
        ZoneRainRenderer.draw(lightTexture, partialTick, camX, camY, camZ);
    }
}
