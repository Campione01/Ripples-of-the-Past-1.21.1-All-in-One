package rotp.core.mixin.creature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.subsystems.creature.CreatureHiding;

@Mixin(LivingEntity.class)
public abstract class CreatureHidingPickabilityMixin {
	@Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$heldCreatureNotPickable(CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof Mob mob && CreatureHiding.isHeldForPicking(mob)) {
			cir.setReturnValue(false);
		}
	}
}
