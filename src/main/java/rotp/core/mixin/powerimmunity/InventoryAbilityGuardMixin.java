package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import rotp.core.subsystems.powerimmunity.GuardedWrites;

@Mixin(Inventory.class)
public abstract class InventoryAbilityGuardMixin {
	@Inject(method = "setItem(ILnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardSet(int slot, ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesItem(jojo_ripples$self(), slot, stack, "Inventory#setItem")) ci.cancel();
	}

	@Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveByIndex(int slot, int count, CallbackInfoReturnable<ItemStack> cir) {
		if (count > 0 && GuardedWrites.refusesRemoval(jojo_ripples$self(), slot, "Inventory#removeItem")) {
			cir.setReturnValue(ItemStack.EMPTY);
		}
	}

	@Inject(method = "removeItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveByStack(ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesRemoval(jojo_ripples$self(), stack, "Inventory#removeItem")) ci.cancel();
	}

	@Inject(method = "removeItemNoUpdate(I)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveWithoutUpdate(int slot, CallbackInfoReturnable<ItemStack> cir) {
		if (GuardedWrites.refusesRemoval(jojo_ripples$self(), slot, "Inventory#removeItemNoUpdate")) cir.setReturnValue(ItemStack.EMPTY);
	}

	@Inject(method = "clearContent()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardClear(CallbackInfo ci) {
		if (GuardedWrites.refusesClearing(jojo_ripples$self(), "Inventory#clearContent")) ci.cancel();
	}

	@Unique
	private Inventory jojo_ripples$self() {
		return (Inventory) (Object) this;
	}
}
