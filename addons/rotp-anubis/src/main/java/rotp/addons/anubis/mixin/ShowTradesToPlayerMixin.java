package rotp.addons.anubis.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.ShowTradesToPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.dwelling.HostRules;

/** Whenever a player is near, a villager's hand is for their wares: what else is in it is gone. The sword stays. */
@Mixin(ShowTradesToPlayer.class)
abstract class ShowTradesToPlayerMixin {
    @Inject(method = "clearHeldItem", at = @At("HEAD"), cancellable = true)
    private static void anubis$laysNoSwordAway(Villager villager, CallbackInfo ci) {
        if (HostRules.staysInHand(villager, EquipmentSlot.MAINHAND)) {
            ci.cancel();
        }
    }

    @Inject(method = "displayAsHeldItem", at = @At("HEAD"), cancellable = true)
    private static void anubis$holdsNothingUpInItsPlace(Villager villager, ItemStack ware, CallbackInfo ci) {
        if (HostRules.staysInHand(villager, EquipmentSlot.MAINHAND)) {
            ci.cancel();
        }
    }
}
