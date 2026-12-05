package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import rotp.core.api.time.EntityTimeRates;

@ApiStatus.Internal
public final class PersonalTime {
	public interface ClientState {
		void jojo_ripples$setPersonalRate(Level level, float rate);
		float jojo_ripples$syncedPersonalRate();
	}

	public interface DamageClock {
		void jojo_ripples$tickDamageInPersonalStop();
	}

	public interface RespawnProtection {
		void jojo_ripples$tickSpawnProtection();
	}

	private PersonalTime() {}

	public static float combine(float base, float personal) {
		if (personal == 1.0F) return base;
		if (base == 0.0F || personal == 0.0F) return 0.0F;
		return (float) Math.max(Float.MIN_VALUE, Math.min(EntityTimeRates.MAX_RATE, (double) base * personal));
	}

	public static void syncClientRate(Entity entity, float rate) {
		if (entity instanceof ClientState state) {
			state.jojo_ripples$setPersonalRate(rate == 1.0F ? null : entity.level(), rate);
		}
	}

	public static float syncedClientRate(Entity entity) {
		return entity instanceof ClientState state ? state.jojo_ripples$syncedPersonalRate() : 1.0F;
	}

	public static void tickDamage(Entity entity) {
		if (entity instanceof DamageClock clock) clock.jojo_ripples$tickDamageInPersonalStop();
		if (entity instanceof ServerPlayer && entity instanceof RespawnProtection protection) {
			protection.jojo_ripples$tickSpawnProtection();
		}
	}
}
