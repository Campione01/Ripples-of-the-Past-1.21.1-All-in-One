package rotp.core.gametest;

import java.util.ArrayList;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** The two events of LivingEntity.die: the death, then the drops of a death no listener cancelled. */
final class GameTestDeaths {
	private GameTestDeaths() {}

	static boolean die(LivingEntity entity, DamageSource source) {
		if (NeoForge.EVENT_BUS.post(new LivingDeathEvent(entity, source)).isCanceled()) {
			return false;
		}
		NeoForge.EVENT_BUS.post(new LivingDropsEvent(entity, source, new ArrayList<>(), false));
		return true;
	}
}
