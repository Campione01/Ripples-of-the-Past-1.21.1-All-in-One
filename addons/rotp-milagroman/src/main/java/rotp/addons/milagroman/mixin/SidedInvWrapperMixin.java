package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;
import rotp.addons.milagroman.Money;

/** The same as {@link InvWrapperMixin}, for what has sides. */
@Mixin(value = SidedInvWrapper.class, remap = false)
abstract class SidedInvWrapperMixin {
    @Shadow
    public abstract ItemStack getStackInSlot(int slot);

    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private void milagroman$refuse(int slot, ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        if (Money.isCursed(stack)) cir.setReturnValue(stack);
    }

    @Inject(method = "extractItem", at = @At("HEAD"), cancellable = true)
    private void milagroman$keep(int slot, int amount, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
        if (amount > 0 && Money.isCursed(getStackInSlot(slot))) cir.setReturnValue(ItemStack.EMPTY);
    }
}
