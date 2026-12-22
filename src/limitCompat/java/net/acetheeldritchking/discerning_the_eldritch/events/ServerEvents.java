package net.acetheeldritchking.discerning_the_eldritch.events;

import net.acetheeldritchking.aces_spell_utils.utils.ASUtils;
import net.acetheeldritchking.discerning_the_eldritch.entity.mobs.bosses.ascended_one.AscendedOneBoss;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Test-only shape of the handler. A test registers it. */
public class ServerEvents {
	public static void livingDamageEventPre(LivingDamageEvent.Pre event) {
		if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) && event.getEntity() instanceof AscendedOneBoss) {
			event.setNewDamage(ASUtils.basicDamageCap(event.getOriginalDamage(), 0, 100));
		}
	}
}
