package rotp.addons.twoh.client.mixin.env;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import rotp.addons.twoh.client.env.EnvPrecipRenderer;
import rotp.addons.twoh.client.env.EnvRainTicker;

/**
 * Precipitation by place while a weather rule is near (ADDENDUM-52 section 3): each column shows its own rule's weather
 * or the world's, the rules' columns seen from outside. Before the dimension's own renderer is asked (the realm's
 * declines all vanilla rain), so a rule rains in the realm too; with no rule near vanilla runs untouched.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererEnvMixin {
    @Shadow
    private int ticks;
    @Shadow
    @Nullable
    private ClientLevel level;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void twoh$envPrecipitation(LightTexture lightTexture, float partialTick, double camX, double camY, double camZ,
                                       CallbackInfo info) {
        if (level != null && EnvPrecipRenderer.render(level, ticks, lightTexture, partialTick, camX, camY, camZ)) {
            info.cancel();
        }
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void twoh$envRainTick(Camera camera, CallbackInfo info) {
        if (level != null && EnvRainTicker.tick(level, ticks, camera)) {
            info.cancel();
        }
    }
}
