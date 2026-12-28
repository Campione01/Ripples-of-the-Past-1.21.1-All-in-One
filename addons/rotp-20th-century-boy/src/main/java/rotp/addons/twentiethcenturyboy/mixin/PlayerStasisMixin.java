package rotp.addons.twentiethcenturyboy.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;

@Mixin(FoodData.class)
abstract class PlayerStasisMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void rotp20cb$pauseHunger(Player player, CallbackInfo ci) {
        if (TwentiethCenturyBoyAddon.defending(player)) {
            ci.cancel();
        }
    }
}
