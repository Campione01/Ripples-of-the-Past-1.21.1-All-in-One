package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.worldrules.WorldRuleDimensionSky;

@Mixin(DerivedLevelData.class)
abstract class TwohDerivedLevelSkyMixin implements WorldRuleDimensionSky {
    @Shadow @Final private ServerLevelData wrapped;

    @Unique private long twoh$timeOffset;
    @Unique private Long twoh$pinnedDayTime;
    @Unique private boolean twoh$localWeather;
    @Unique private boolean twoh$raining;
    @Unique private boolean twoh$thundering;
    @Unique private int twoh$rainTime;
    @Unique private int twoh$thunderTime;
    @Unique private int twoh$clearTime;

    @Override
    public void twoh$setLocalDayTime(long dayTime) {
        twoh$timeOffset = dayTime - wrapped.getDayTime();
    }

    @Override
    public void twoh$pinLocalDayTime(long dayTime) {
        twoh$pinnedDayTime = dayTime;
    }

    @Override
    public void twoh$enableLocalWeather() {
        if (twoh$localWeather) return;
        twoh$raining = wrapped.isRaining();
        twoh$thundering = wrapped.isThundering();
        twoh$rainTime = wrapped.getRainTime();
        twoh$thunderTime = wrapped.getThunderTime();
        twoh$clearTime = wrapped.getClearWeatherTime();
        twoh$localWeather = true;
    }

    @Inject(method = "getDayTime", at = @At("RETURN"), cancellable = true)
    private void twoh$readLocalDayTime(CallbackInfoReturnable<Long> result) {
        if (twoh$pinnedDayTime != null) {
            result.setReturnValue(twoh$pinnedDayTime);
        } else if (twoh$timeOffset != 0) {
            result.setReturnValue(result.getReturnValueJ() + twoh$timeOffset);
        }
    }

    @Inject(method = "isRaining", at = @At("HEAD"), cancellable = true)
    private void twoh$readLocalRain(CallbackInfoReturnable<Boolean> result) {
        if (twoh$localWeather) result.setReturnValue(twoh$raining);
    }

    @Inject(method = "isThundering", at = @At("HEAD"), cancellable = true)
    private void twoh$readLocalThunder(CallbackInfoReturnable<Boolean> result) {
        if (twoh$localWeather) result.setReturnValue(twoh$thundering);
    }

    @Inject(method = "getRainTime", at = @At("HEAD"), cancellable = true)
    private void twoh$readLocalRainTime(CallbackInfoReturnable<Integer> result) {
        if (twoh$localWeather) result.setReturnValue(twoh$rainTime);
    }

    @Inject(method = "getThunderTime", at = @At("HEAD"), cancellable = true)
    private void twoh$readLocalThunderTime(CallbackInfoReturnable<Integer> result) {
        if (twoh$localWeather) result.setReturnValue(twoh$thunderTime);
    }

    @Inject(method = "getClearWeatherTime", at = @At("HEAD"), cancellable = true)
    private void twoh$readLocalClearTime(CallbackInfoReturnable<Integer> result) {
        if (twoh$localWeather) result.setReturnValue(twoh$clearTime);
    }

    @Inject(method = "setRaining", at = @At("TAIL"))
    private void twoh$writeLocalRain(boolean raining, CallbackInfo callback) {
        if (twoh$localWeather) twoh$raining = raining;
    }

    @Inject(method = "setThundering", at = @At("TAIL"))
    private void twoh$writeLocalThunder(boolean thundering, CallbackInfo callback) {
        if (twoh$localWeather) twoh$thundering = thundering;
    }

    @Inject(method = "setRainTime", at = @At("TAIL"))
    private void twoh$writeLocalRainTime(int rainTime, CallbackInfo callback) {
        if (twoh$localWeather) twoh$rainTime = rainTime;
    }

    @Inject(method = "setThunderTime", at = @At("TAIL"))
    private void twoh$writeLocalThunderTime(int thunderTime, CallbackInfo callback) {
        if (twoh$localWeather) twoh$thunderTime = thunderTime;
    }

    @Inject(method = "setClearWeatherTime", at = @At("TAIL"))
    private void twoh$writeLocalClearTime(int clearTime, CallbackInfo callback) {
        if (twoh$localWeather) twoh$clearTime = clearTime;
    }
}