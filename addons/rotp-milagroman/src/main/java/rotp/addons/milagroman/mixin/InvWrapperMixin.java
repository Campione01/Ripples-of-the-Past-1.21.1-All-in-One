package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import rotp.addons.milagroman.Money;

/** Pipes and machines do not move cursed money. A player's own inventory is no machine. */
@Mixin(value = InvWrapper.class, remap = false)
abstract class InvWrapperMixin {
    @Shadow @Final private Container inv;

    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private void milagroman$refuse(int slot, ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        if (Money.isCursed(stack) && !(inv instanceof Inventory)) cir.setReturnValue(stack);
    }

    @Inject(method = "extractItem", at = @At("HEAD"), cancellable = true)
    private void milagroman$keep(int slot, int amount, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        if (amount > 0 && Money.isCursed(inv.getItem(slot)) && !(inv instanceof Inventory)) cir.setReturnValue(ItemStack.EMPTY);
    }
}
