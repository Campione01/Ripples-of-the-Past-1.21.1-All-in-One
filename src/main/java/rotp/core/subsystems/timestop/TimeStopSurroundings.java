package rotp.core.subsystems.timestop;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;

import rotp.core.api.timestop.StoppedTime;
import rotp.core.core.JojoMod;

/**
 * Fire and frost that come from nobody do not hurt whoever moves in stopped time (StoppedTime#movesIn); how long a body
 * still burns and how cold it is are held by the mixins TimeStopBurningMixin, TimeStopFireBlockMixin and
 * TimeStopFrostMixin.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeStopSurroundings {
	private TimeStopSurroundings() {}

	// before the damage events: no hurt sound, no flash, no worn armour
	@SubscribeEvent
	public static void onInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
		DamageSource source = event.getSource();
		if (source.getEntity() == null && source.getDirectEntity() == null
				&& (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FREEZING))
				&& StoppedTime.movesIn(event.getEntity())) {
			event.setInvulnerable(true);
		}
	}
}
