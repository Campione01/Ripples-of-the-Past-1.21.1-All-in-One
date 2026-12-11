package rotp.addons.twoh.overwrite.race.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

@Mixin(PlayerPower.class)
abstract class PlayerPowerNativeRaceMixin {
    @Inject(method = "setPowerType", at = @At("RETURN"), remap = false)
    private void twoh$observeNativeRace(PlayerPowerType<?> type, CallbackInfo callback) {
        RaceChange.observeNativeRace(((PlayerPower) (Object) this).getUser());
    }
}
