package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import rotp.core.api.damage.LimitBreakingHits;

/** The Ascended One's cap is set in its mod's own handler, after the hit was restored. */
@Pseudo
@Mixin(targets = "net.acetheeldritchking.discerning_the_eldritch.events.ServerEvents", remap = false)
abstract class AscendedOneCapMixin {
	@ModifyExpressionValue(method = "livingDamageEventPre(Lnet/neoforged/neoforge/event/entity/living/LivingDamageEvent$Pre;)V", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/acetheeldritchking/aces_spell_utils/utils/ASUtils;basicDamageCap(FFF)F"))
	private static float jojo_ripples$wholeHit(float capped, LivingDamageEvent.Pre event) {
		return LimitBreakingHits.active(event.getEntity(), event.getSource()) ? Math.max(capped, event.getNewDamage()) : capped;
	}
}
