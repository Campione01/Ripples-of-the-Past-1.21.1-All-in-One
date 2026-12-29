package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.d4c.D4CCorpseProtection;

@Mixin(Wolf.class)
abstract class CorpseWolfArmorMixin {
    @ModifyArg(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V"),
            index = 0)
    private int d4c$spareWolfArmor(int wear) {
        return D4CCorpseProtection.directArmorWear((Wolf) (Object) this, EquipmentSlot.BODY, wear);
    }
}
