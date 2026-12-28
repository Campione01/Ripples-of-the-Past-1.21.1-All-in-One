package rotp.addons.sugarmountain.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SpringViolations;

@Mixin(ArmorStand.class)
abstract class ViolationArmorStandMixin {
    @Inject(method = "setItemSlot", at = @At("TAIL"))
    private void sugarMountain$equipped(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
        ArmorStand stand = (ArmorStand) (Object) this;
        SpringViolations.placed(stand.level(), stand.getItemBySlot(slot));
    }
}
