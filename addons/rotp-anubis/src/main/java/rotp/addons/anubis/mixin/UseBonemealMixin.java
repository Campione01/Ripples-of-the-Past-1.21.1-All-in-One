package rotp.addons.anubis.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.UseBonemeal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.anubis.dwelling.HostRules;

/** A farmer at work has bone meal in the hand and empties it afterwards, whatever is in it by then. The sword stays. */
@Mixin(UseBonemeal.class)
abstract class UseBonemealMixin {
    // By their whole names: each has a bridge beside it that is called the same.
    @WrapWithCondition(method = {
            "start(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;J)V",
            "stop(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;J)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/npc/Villager;setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V"))
    private boolean anubis$laysNoSwordAway(Villager villager, EquipmentSlot slot, ItemStack thing) {
        return !HostRules.staysInHand(villager, slot);
    }
}
