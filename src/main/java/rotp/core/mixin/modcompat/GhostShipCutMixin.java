package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.core.api.damage.LimitBreakingHits;

/** At half health the ship takes a fifth of a hit, unless its anchor passes the hit on. */
@Pseudo
@Mixin(targets = "server.ghostship.GhostShipMod", remap = false)
abstract class GhostShipCutMixin {
	// Its handler is a lambda, whose name is the compiler's.
	@ModifyExpressionValue(method = "*(Lnet/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre;)V", require = 0, at = @At(value = "INVOKE",
			target = "Lserver/ghostship/ShipEntity;receivingAnchorDamage()Z"))
	private static boolean jojo_ripples$wholeHit(boolean whole, LivingDamageEvent.Pre event) {
		return whole || LimitBreakingHits.active(event.getEntity(), event.getSource());
	}
}
