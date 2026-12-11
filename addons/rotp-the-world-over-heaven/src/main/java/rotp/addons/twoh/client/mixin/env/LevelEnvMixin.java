package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.Level;
import rotp.addons.twoh.client.env.EnvClient;

/**
 * The client level reports the camera's weather and time while an environment rule exists (ADDENDUM-52 section 3):
 * vanilla's sky, light map, fog, clouds and rain sound, and a shader pack's rain strength and world time, read these.
 * The server's levels (the integrated server's too) are never touched; the clock itself (tickTime) reads the level data.
 */
@Mixin(Level.class)
abstract class LevelEnvMixin {
    @Shadow
    @Final
    public boolean isClientSide;

    @Inject(method = "getRainLevel", at = @At("RETURN"), cancellable = true)
    private void twoh$envRain(float delta, CallbackInfoReturnable<Float> result) {
        if (isClientSide && EnvClient.on()) {
            result.setReturnValue(EnvClient.rain((Level) (Object) this, delta));
        }
    }

    @Inject(method = "getThunderLevel", at = @At("RETURN"), cancellable = true)
    private void twoh$envThunder(float delta, CallbackInfoReturnable<Float> result) {
        if (isClientSide && EnvClient.on()) {
            result.setReturnValue(EnvClient.thunder((Level) (Object) this, delta));
        }
    }

    @Inject(method = "getDayTime", at = @At("RETURN"), cancellable = true)
    private void twoh$envDayTime(CallbackInfoReturnable<Long> result) {
        if (isClientSide && EnvClient.timeOn((Level) (Object) this)) {
            result.setReturnValue(EnvClient.dayTime((Level) (Object) this));
        }
    }
}
