package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.effects.DamageItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.d4c.D4CCorpseProtection;

@Mixin(DamageItem.class)
abstract class CorpseEnchantmentWearMixin {
    @ModifyArg(method = "apply", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V"), index = 0)
    private int d4c$spareEnchantedArmor(int wear, @Local(argsOnly = true) EnchantedItemInUse item) {
        LivingEntity owner = item.owner();
        EquipmentSlot slot = item.inSlot();
        return owner != null && slot != null && slot.isArmor() && owner.getItemBySlot(slot) == item.itemStack()
                ? D4CCorpseProtection.directArmorWear(owner, slot, wear) : wear;
    }
}
