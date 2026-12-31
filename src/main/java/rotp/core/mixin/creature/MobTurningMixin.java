package rotp.core.mixin.creature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Local;

import rotp.core.subsystems.creature.CreatureTurning;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

@Mixin(Mob.class)
abstract class MobTurningMixin {
	// Not every mod posts LivingConversionEvent.Post after it, and by then the old body is gone.
	@Inject(method = "convertTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;discard()V"))
	private void jojo_ripples$goesOnWithItsStand(EntityType<?> type, boolean transferInventory,
			CallbackInfoReturnable<Mob> callback, @Local Mob into) {
		CreatureTurning.convertedTo((Mob) (Object) this, into);
	}
}
