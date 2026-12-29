package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import rotp.addons.milagroman.Money;

/** The inventory most machines of other mods are made of: cursed money does not go in. */
@Mixin(value = ItemStackHandler.class, remap = false)
abstract class ItemStackHandlerMixin {
    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private void milagroman$refuse(int slot, ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        if (Money.isCursed(stack)) cir.setReturnValue(stack);
    }
}
