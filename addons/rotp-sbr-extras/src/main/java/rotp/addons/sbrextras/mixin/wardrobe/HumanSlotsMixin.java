package rotp.addons.sbrextras.mixin.wardrobe;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

@Mixin(value = ClothesSlotType.class, remap = false)
abstract class HumanSlotsMixin {
    @Inject(method = "canEquip", at = @At("HEAD"), cancellable = true)
    private static void sbrExtras$humanSlots(ItemStack stack, ClothesSlotType slot, CallbackInfoReturnable<Boolean> cir) {
        if (StorySets.isTack(stack)) cir.setReturnValue(false);
    }
}
