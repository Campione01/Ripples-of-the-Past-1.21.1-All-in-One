package rotp.core.impl.powers.hamon.sunburst;

import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SunburstEvents {
	private SunburstEvents() {}

	/** A body that has burst dies of that alone; commands and the void still reach it. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onDamage(LivingIncomingDamageEvent event) {
		LivingEntity entity = event.getEntity();
		if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				&& SunburstState.existing(entity).filter(SunburstState::refusesDamage).isPresent()) {
			event.setCanceled(true);
		}
	}

	/** Leaving the world does not save a body that has burst. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		SunburstState.existing(event.getEntity()).filter(SunburstState::isLocked).ifPresent(SunburstState::settle);
	}

	/** A body the rewind has put back was not burning then. */
	@SubscribeEvent
	public static void onRewindApplied(RewindAppliedEvent event) {
		SunburstState.forEachNotWhole(state -> {
			LivingEntity entity = state.entity();
			if (entity.level() == event.getLevel() && !event.isExcluded(entity)
					&& event.getRegion().intersects(entity.getBoundingBox())) {
				state.clear();
			}
		});
	}
}
