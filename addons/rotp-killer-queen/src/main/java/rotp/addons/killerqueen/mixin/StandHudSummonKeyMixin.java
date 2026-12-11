package rotp.addons.killerqueen.mixin;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.killerqueen.KillerQueenStandType;
import rotp.addons.killerqueen.btd.BitesTheDustService;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;

@Mixin(value = NoSummonStandType.class, remap = false)
abstract class StandHudSummonKeyMixin {
    @Inject(method = "standHudAfterSummonKey(Lrotp/core/powersystem/standpower/StandPower;"
            + "Lrotp/core/powersystem/standpower/type/NoSummonStandType$StandHud;)"
            + "Lrotp/core/powersystem/standpower/type/NoSummonStandType$StandHud;",
            at = @At("HEAD"), cancellable = true)
    private static void toggleLodgedHud(@Nullable StandPower power, StandHud hud,
            CallbackInfoReturnable<StandHud> callback) {
        if (power != null && power.hasPower() && power.getPowerType() instanceof KillerQueenStandType
                && BitesTheDustService.hasLodgedHost(power.getUser())) {
            // Keep a close pressed during unsummon sync closed when the Stand entity disappears.
            callback.setReturnValue(NoSummonStandType.standHudAfterModeKey(hud, power.isSummoned()));
        }
    }
}
