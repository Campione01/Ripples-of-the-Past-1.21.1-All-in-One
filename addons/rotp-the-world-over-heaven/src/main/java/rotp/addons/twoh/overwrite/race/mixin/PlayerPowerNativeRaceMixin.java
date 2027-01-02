package rotp.addons.twoh.overwrite.race.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.core.powersystem.playerpower.PlayerPower;

@Mixin(PlayerPower.class)
abstract class PlayerPowerNativeRaceMixin {
    // every way of getting, losing or replacing a power on the server goes through one of these two
    @Inject(method = {"give", "take"}, at = @At("RETURN"), remap = false)
    private void twoh$observeNativeRace(CallbackInfo callback) {
        RaceChange.observeNativeRace(((PlayerPower) (Object) this).getUser());
    }
}
