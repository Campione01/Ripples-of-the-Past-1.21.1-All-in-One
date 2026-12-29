package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.d4c.D4CCorpseProtection;

@Mixin({Zombie.class, AbstractSkeleton.class})
abstract class CorpseSunHelmetMixin {
    @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"), index = 0)
    private int d4c$spareSunlitHelmet(int damage) {
        LivingEntity holder = (LivingEntity) (Object) this;
        int before = holder.getItemBySlot(EquipmentSlot.HEAD).getDamageValue();
        return before + D4CCorpseProtection.directArmorWear(holder, EquipmentSlot.HEAD, damage - before);
    }
}
