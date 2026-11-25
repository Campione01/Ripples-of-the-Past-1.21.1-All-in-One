package rotp.core.mixin.creature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.api.creature.CreatureBonds;

import net.minecraft.world.entity.Entity;

/**
 * A bonded creature and its owner (his Stand) or another creature of his are allies, both ways: his tamed animals and
 * his sweeping blows leave his creatures alone, and they him.
 */
@Mixin(Entity.class)
public abstract class EntityIsAlliedToBondMixin {
	@Inject(method = "isAlliedTo(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$alliedByBond(Entity other, CallbackInfoReturnable<Boolean> cir) {
		if (other != null && CreatureBonds.alliedByBond((Entity) (Object) this, other)) {
			cir.setReturnValue(true);
		}
	}
}
