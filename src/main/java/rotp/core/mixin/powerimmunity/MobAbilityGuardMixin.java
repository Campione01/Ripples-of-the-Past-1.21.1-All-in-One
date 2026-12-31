package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.core.subsystems.powerimmunity.GuardedWrites;

@Mixin(Mob.class)
public abstract class MobAbilityGuardMixin {
	@Inject(method = "setTarget(Lnet/minecraft/world/entity/LivingEntity;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTarget(LivingEntity prey, CallbackInfo ci) {
		if (GuardedWrites.refusesTarget((Mob) (Object) this, prey, "Mob#setTarget")) ci.cancel();
	}

	@Inject(method = "setNoAi(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardAi(boolean noAi, CallbackInfo ci) {
		if (GuardedWrites.refusesMindlessness((Mob) (Object) this, noAi, "Mob#setNoAi")) ci.cancel();
	}

	@Inject(method = "setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardEquipment(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
		if (GuardedWrites.refusesEquipment((Mob) (Object) this, slot, stack, "LivingEntity#setItemSlot")) ci.cancel();
	}
}
