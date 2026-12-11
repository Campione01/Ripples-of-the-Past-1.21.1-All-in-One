package rotp.addons.weatherreport.mixin;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.weatherreport.state.WeatherReportWorldEffects;

@Mixin(ServerLevel.class)
public abstract class ServerLevelWeatherMixin {
    @Inject(method = {"setWeatherParameters", "resetWeatherCycle"}, at = @At("HEAD"))
    private void rotpWr$replaceWeather(CallbackInfo ci) {
        WeatherReportWorldEffects.release((ServerLevel) (Object) this);
    }

    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"))
    private void rotpWr$beforeWeatherCycle(CallbackInfo ci) {
        WeatherReportWorldEffects.beforeWeatherCycle((ServerLevel) (Object) this);
    }

    @Inject(method = "advanceWeatherCycle", at = @At("RETURN"))
    private void rotpWr$afterWeatherCycle(CallbackInfo ci) {
        WeatherReportWorldEffects.afterWeatherCycle((ServerLevel) (Object) this);
    }
}
