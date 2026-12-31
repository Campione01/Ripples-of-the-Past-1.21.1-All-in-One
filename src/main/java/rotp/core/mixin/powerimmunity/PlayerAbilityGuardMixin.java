package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.GuardedWrites;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(Player.class)
public abstract class PlayerAbilityGuardMixin {
	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDrop(ItemStack stack, boolean named, CallbackInfoReturnable<ItemEntity> cir) {
		if (GuardedWrites.refusesDrop((Player) (Object) this, stack, "Player#drop")) cir.setReturnValue(null);
	}

	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardScatteredDrop(ItemStack stack, boolean around, boolean named,
			CallbackInfoReturnable<ItemEntity> cir) {
		if (GuardedWrites.refusesDrop((Player) (Object) this, stack, "Player#drop")) cir.setReturnValue(null);
	}

	@Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemove(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((Player) (Object) this, Kind.VITALS, "Entity#remove")) ci.cancel();
	}

	@Inject(method = "setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardEquipment(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesEquipment((Player) (Object) this, slot, stack, "LivingEntity#setItemSlot")) ci.cancel();
	}
}
