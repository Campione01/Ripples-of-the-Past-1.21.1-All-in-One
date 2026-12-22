package rotp.core.api.item;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.soul.descent.SoulDescents;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;

/**
 * Owner-keyed, deny-dominant physical hand-use blockers.
 *
 * <p>Providers are queried in registration order on both logical sides.
 * Provider failures leave the core hand-free result unchanged.</p>
 */
public final class LivingHandUseBlockers {
	private static final Map<ResourceLocation, LivingHandUseBlocker>
			BLOCKERS = new LinkedHashMap<>();
	private static final Map<ResourceLocation, LivingHandUseBlocker>
			ITEM_USE_BLOCKERS = new LinkedHashMap<>();

	private LivingHandUseBlockers() {}

	public static synchronized void register(
			ResourceLocation owner,
			LivingHandUseBlocker blocker) {
		register(BLOCKERS, owner, blocker);
	}

	/**
	 * Refuses the use of the item in a hand, as an add-on's own
	 * right-click listener does, and leaves the hand itself alone: it
	 * stays free for what needs an empty hand, such as the summoning of
	 * a Stand held in it. Only {@link #canUseHand} asks it.
	 */
	public static synchronized void registerItemUse(
			ResourceLocation owner,
			LivingHandUseBlocker blocker) {
		register(ITEM_USE_BLOCKERS, owner, blocker);
	}

	private static void register(
			Map<ResourceLocation, LivingHandUseBlocker> blockers,
			ResourceLocation owner,
			LivingHandUseBlocker blocker) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(blocker, "blocker");
		if (blockers.putIfAbsent(owner, blocker) != null) {
			throw new IllegalStateException(
					"Duplicate living hand-use blocker: " + owner);
		}
	}

	/**
	 * Whether this body may use this hand now, on either logical side.
	 *
	 * <p>For a trigger with a packet of its own: it gets none of the
	 * interaction events that refuse vanilla's right click.</p>
	 */
	public static boolean canUseHand(
			LivingEntity entity,
			InteractionHand hand) {
		boolean stopped = entity.level().isClientSide()
				? TimeStopState.shouldFreezeClientEntity(entity)
				: TimeStopState.shouldFreezeOnServer(entity);
		return !stopped
				&& !ModStatusEffects.isStunned(entity)
				&& !EntityTimeRates.isPersonallyFrozen(entity)
				&& !SoulDescents.isDescending(entity)
				&& !isRowing(entity)
				&& !isBlocked(entity, hand)
				&& !isBlocked(ITEM_USE_BLOCKERS, entity, hand);
	}

	// LocalPlayer.isHandsBusy, which only the player's own client has. A
	// riding player's client sends the server these two.
	private static boolean isRowing(LivingEntity entity) {
		return entity instanceof Player player
				&& player.getControlledVehicle() instanceof Boat
				&& (player.xxa != 0.0F || player.zza != 0.0F);
	}

	@ApiStatus.Internal
	public static boolean isBlocked(
			LivingEntity entity,
			InteractionHand hand) {
		return isBlocked(BLOCKERS, entity, hand);
	}

	private static boolean isBlocked(
			Map<ResourceLocation, LivingHandUseBlocker> blockers,
			LivingEntity entity,
			InteractionHand hand) {
		Objects.requireNonNull(entity, "entity");
		Objects.requireNonNull(hand, "hand");
		List<Map.Entry<ResourceLocation, LivingHandUseBlocker>>
				snapshot;
		synchronized (LivingHandUseBlockers.class) {
			snapshot = new ArrayList<>(blockers.entrySet());
		}
		for (Map.Entry<ResourceLocation, LivingHandUseBlocker>
				entry : snapshot) {
			try {
				if (entry.getValue().isBlocked(entity, hand)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error(
						"Living hand-use blocker {} failed.",
						entry.getKey(),
						error);
			}
		}
		return false;
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(BLOCKERS.keySet());
	}

	static synchronized void resetForTests() {
		BLOCKERS.clear();
		ITEM_USE_BLOCKERS.clear();
	}
}
