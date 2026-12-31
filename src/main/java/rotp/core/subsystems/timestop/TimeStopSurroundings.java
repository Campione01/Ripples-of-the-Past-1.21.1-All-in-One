package rotp.core.subsystems.timestop;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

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

	// Only the harm rests. The body is not invulnerable to it: that question also decides whether cold can be put on it by
	// somebody's hand (DamageUtil#isImmuneToCold), and that goes on. Cancelled here, the hurt has no sound and no flash.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onIncomingDamage(LivingIncomingDamageEvent event) {
		DamageSource source = event.getSource();
		if (source.getEntity() == null && source.getDirectEntity() == null
				&& (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FREEZING))
				&& StoppedTime.movesIn(event.getEntity())) {
			event.setCanceled(true);
		}
	}
}
