package rotp.addons.sbrextras.mixin.wardrobe;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.wardrobe.StorySets;

// The machine's player slots bypass ClothesSlotType.canEquip, including on quick craft.
@Mixin(targets = "rotp.core.mechanics.clothes.sewing.SewingMachineContainer$1", remap = false)
abstract class SewingWearSlotMixin {
    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void sbrExtras$wearClothing(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (StorySets.isTack(stack)) cir.setReturnValue(false);
    }
}
