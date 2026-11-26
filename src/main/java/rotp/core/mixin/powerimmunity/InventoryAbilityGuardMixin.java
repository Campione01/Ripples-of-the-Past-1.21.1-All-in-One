package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(Inventory.class)
public abstract class InventoryAbilityGuardMixin {
	@Shadow @Final public Player player;

	@Inject(method = "setItem(ILnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardSet(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(player, Kind.INVENTORY, "Inventory#setItem")) ci.cancel();
	}

	@Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveByIndex(CallbackInfoReturnable<ItemStack> cir) {
		if (PowerAbilityGuards.deny(player, Kind.INVENTORY, "Inventory#removeItem")) cir.setReturnValue(ItemStack.EMPTY);
	}

	@Inject(method = "removeItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveByStack(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(player, Kind.INVENTORY, "Inventory#removeItem")) ci.cancel();
	}

	@Inject(method = "removeItemNoUpdate(I)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemoveWithoutUpdate(CallbackInfoReturnable<ItemStack> cir) {
		if (PowerAbilityGuards.deny(player, Kind.INVENTORY, "Inventory#removeItemNoUpdate")) cir.setReturnValue(ItemStack.EMPTY);
	}

	@Inject(method = "clearContent()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardClear(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(player, Kind.INVENTORY, "Inventory#clearContent")) ci.cancel();
	}
}
