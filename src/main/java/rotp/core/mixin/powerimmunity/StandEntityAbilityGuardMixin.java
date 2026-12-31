package rotp.core.mixin.powerimmunity;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.powerimmunity.GuardedWrites;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(value = StandEntity.class, remap = false)
public abstract class StandEntityAbilityGuardMixin {
	@WrapMethod(method = "knockback(DDD)V", remap = false)
	private void jojo_ripples$guardKnockback(double strength, double x, double z, Operation<Void> original) {
		StandEntity target = (StandEntity) (Object) this;
		if (GuardedWrites.refusesKnockback(target, strength, "LivingEntity#knockback")) return;
		boolean tracking = PowerAbilityGuards.beginKnockback(target);
		try {
			original.call(strength, x, z);
		}
		finally {
			if (tracking) PowerAbilityGuards.endKnockback(target);
		}
	}

	@Inject(method = "setHealth(F)V", at = @At("HEAD"), cancellable = true, remap = false)
	private void jojo_ripples$guardHealth(float health, CallbackInfo ci) {
		if (GuardedWrites.refusesHealth((StandEntity) (Object) this, health, "LivingEntity#setHealth")) ci.cancel();
	}

	@Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true, remap = false)
	private void jojo_ripples$guardRemove(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((StandEntity) (Object) this, Kind.VITALS, "Entity#remove")) ci.cancel();
	}

	@Inject(method = "setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void jojo_ripples$guardEquipment(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesEquipment((StandEntity) (Object) this, slot, stack, "LivingEntity#setItemSlot")) ci.cancel();
	}
}
