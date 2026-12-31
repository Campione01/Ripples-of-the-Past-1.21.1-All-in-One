package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.GuardedWrites;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(ArmorStand.class)
public abstract class ArmorStandAbilityGuardMixin {
	@Inject(method = "setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardEquipment(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesEquipment((ArmorStand) (Object) this, slot, stack, "LivingEntity#setItemSlot")) ci.cancel();
	}

	@Inject(method = "setInvisible(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardVisibility(boolean invisible, CallbackInfo ci) {
		if (GuardedWrites.refusesInvisibility((ArmorStand) (Object) this, invisible, "Entity#setInvisible")) ci.cancel();
	}

	@Inject(method = "kill()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardKill(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((ArmorStand) (Object) this, Kind.VITALS, "LivingEntity#kill")) ci.cancel();
	}
}
