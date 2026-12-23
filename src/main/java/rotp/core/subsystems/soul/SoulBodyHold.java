package rotp.core.subsystems.soul;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import rotp.core.core.JojoMod;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Keeps a dead body in the level while its soul ascends, for the soul ends with it. The soul holds the body's death
 * timer too, but only in its own ticks: in a time field the body may take several between two of those. Server thread
 * only.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SoulBodyHold {
	// LivingEntity.tickDeath takes the body away at 20
	static final int KEPT_DEATH_TIME = 18;

	private static final Set<SoulEntity> ASCENDING = Collections.newSetFromMap(new IdentityHashMap<>());

	private SoulBodyHold() {}

	static void begin(SoulEntity soul) {
		ASCENDING.add(soul);
	}

	static void end(SoulEntity soul) {
		ASCENDING.remove(soul);
	}

	@SubscribeEvent
	public static void onEntityTick(EntityTickEvent.Post event) {
		if (event.getEntity().level().isClientSide() || ASCENDING.isEmpty()
				|| !(event.getEntity() instanceof LivingEntity body) || body.deathTime <= KEPT_DEATH_TIME) {
			return;
		}
		for (SoulEntity soul : ASCENDING) {
			if (soul.getOriginEntity() == body) {
				body.deathTime = KEPT_DEATH_TIME;
				return;
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		ASCENDING.clear();
	}
}
