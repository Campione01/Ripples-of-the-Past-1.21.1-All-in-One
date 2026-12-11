package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;

@Mixin(Player.class)
abstract class TwohPlayerSleepTimeMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isDay()Z"))
    private boolean twoh$localSleepContinuationDaytime(boolean vanilla) {
        Player player = (Player) (Object) this;
        return WorldRuleDaylightHooks.sleepDaytime(player,
                player.getSleepingPos().orElse(player.blockPosition()), vanilla);
    }
}
