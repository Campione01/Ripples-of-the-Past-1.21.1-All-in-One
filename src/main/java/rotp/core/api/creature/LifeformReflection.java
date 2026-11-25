package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Whom a counting Gold Experience lifeform turns hits back on. As in 1.16 it turns back everyone's, its creator's and
 * his friends' too; a Stand registered here spares them instead, and their hits on its user's counting lifeforms are
 * cancelled (the owner: 「也會反彈，黃鎮除外」 — Requiem). Decided by the creator's Stand at the moment of the hit. A hit of
 * the creator or a friend that is turned back earns the creator no Resolve. A lifeform past its counting time turns
 * nothing back. A Stand may turn hits back its own way ({@link #registerReflector}: Requiem's damage, which nothing
 * stops).
 */
public final class LifeformReflection {
	private static final Set<ResourceLocation> SPARING = ConcurrentHashMap.newKeySet();
	private static final Map<ResourceLocation, Reflector> REFLECTORS = new ConcurrentHashMap<>();

	/** How a hit on its user's counting lifeform goes back to the attacker; true when it hurt him. */
	@FunctionalInterface
	public interface Reflector {
		boolean reflect(StandPower creator, LivingEntity lifeform, LivingEntity attacker, DamageSource source, float amount);
	}

	private LifeformReflection() {}

	/** Both sides, in the mod constructor: this Stand's users' lifeforms spare them and their friends. */
	public static void spareCreatorAndFriends(ResourceLocation standId) {
		SPARING.add(Objects.requireNonNull(standId, "standId"));
	}

	/** Whether the creator's Stand now spares him and his friends. */
	public static boolean sparesCreatorAndFriends(@Nullable StandPower creator) {
		return creator != null && creator.getPowerType() != null && SPARING.contains(creator.getPowerType().getId());
	}

	/** Server, in the mod constructor: this Stand's users' lifeforms turn hits back this way (else the hit itself). */
	public static void registerReflector(ResourceLocation standId, Reflector reflector) {
		REFLECTORS.put(Objects.requireNonNull(standId, "standId"), Objects.requireNonNull(reflector, "reflector"));
	}

	/** Turns the hit back on the attacker, by the creator's Stand's way; true when it hurt him. */
	public static boolean reflect(@Nullable StandPower creator, LivingEntity lifeform, LivingEntity attacker,
			DamageSource source, float amount) {
		Reflector reflector = creator != null && creator.getPowerType() != null
				? REFLECTORS.get(creator.getPowerType().getId()) : null;
		return reflector != null ? reflector.reflect(creator, lifeform, attacker, source, amount) : attacker.hurt(source, amount);
	}

	@ApiStatus.Internal
	public static void forget(ResourceLocation standId) {
		SPARING.remove(standId);
		REFLECTORS.remove(standId);
	}
}
