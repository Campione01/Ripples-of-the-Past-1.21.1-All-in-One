package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;

@Mixin(ServerPlayer.class)
abstract class TwohServerPlayerSleepTimeMixin {
    // NeoForge computes the vanilla result inside a supplier before posting CanPlayerSleepEvent.
    @Dynamic("NeoForge's vanilla sleep-result supplier")
    @ModifyExpressionValue(
            method = "name=/^lambda\\$startSleepInBed\\$[0-9]+$/ "
                    + "desc=/^\\(Lnet\\/minecraft\\/core\\/BlockPos;\\)Lcom\\/mojang\\/datafixers\\/util\\/Either;$/",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isDay()Z"),
            require = 1, allow = 1)
    private boolean twoh$localSleepStartDaytime(boolean vanilla, @Local(argsOnly = true) BlockPos bed) {
        return WorldRuleDaylightHooks.sleepDaytime((ServerPlayer) (Object) this, bed, vanilla);
    }
}
