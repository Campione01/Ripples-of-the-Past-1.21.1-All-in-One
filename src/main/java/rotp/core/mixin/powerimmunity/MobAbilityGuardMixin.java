package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Mob;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(Mob.class)
public abstract class MobAbilityGuardMixin {
	@Inject(method = "setTarget(Lnet/minecraft/world/entity/LivingEntity;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTarget(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((Mob) (Object) this, Kind.CONTROL, "Mob#setTarget")) ci.cancel();
	}

	@Inject(method = "setNoAi(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardAi(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((Mob) (Object) this, Kind.CONTROL, "Mob#setNoAi")) ci.cancel();
	}

	@Inject(method = "setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardEquipment(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((Mob) (Object) this, Kind.INVENTORY, "LivingEntity#setItemSlot")) ci.cancel();
	}
}
