package rotp.core.api.skillbar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.Power;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Owner-keyed second rings the add-ons put on the core's ability selection wheel. Register from the client setup.
 *
 * <p>A wheel shows one such ring at a time: among the providers that answer, the highest priority wins, equal priorities in
 * the order of their owner IDs. The ring has its own band beside the abilities' ring, which stays where it is. The player
 * picks by the pointer's distance and angle, or by the scroll, which runs on from the abilities (and the bar's extra row)
 * into the ring; the number keys act on the ring while the pointer is on it. Letting go of the wheel's key, a click or the
 * bar's use key takes the entry pointed at; Escape takes nothing. No key of its own, and without an answer the wheel is the
 * core's alone. A provider that fails is logged once and left out.</p>
 */
public final class SelectionWheelRings {
	public static final int DEFAULT_PRIORITY = 0;

	private static final Map<ResourceLocation, Registration> PROVIDERS = new LinkedHashMap<>();
	private static final Set<String> REPORTED = new HashSet<>();
	private static volatile List<Registration> snapshot = List.of();

	private SelectionWheelRings() {}

	public static void register(ResourceLocation owner, SelectionWheelRingProvider provider) {
		register(owner, DEFAULT_PRIORITY, provider);
	}

	public static synchronized void register(ResourceLocation owner, int priority, SelectionWheelRingProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, new Registration(owner, priority, provider)) != null) {
			throw new IllegalStateException("Duplicate selection wheel ring provider: " + owner);
		}
		publishSnapshot();
	}

	/** The ring the wheel of this power's abilities shows for the player now, with its owner; null for none. */
	@ApiStatus.Internal
	@Nullable
	public static Active resolve(@Nullable Player player, @Nullable Power<?> power) {
		if (player == null) {
			return null;
		}
		for (Registration registration : snapshot) {
			try {
				SelectionWheelRing ring = registration.provider().ring(player, power);
				if (ring != null) {
					return new Active(registration.owner(), ring);
				}
			}
			catch (RuntimeException error) {
				logOnce(registration.owner(), "ring", error);
			}
		}
		return null;
	}

	/** Calls the add-on back with the entry of this id, if the ring still has it and it can be picked. Whether it did. */
	@ApiStatus.Internal
	public static boolean pick(Active active, @Nullable ResourceLocation id) {
		int place = active.ring().placeOf(id);
		if (place < 0 || !active.ring().places().get(place).canPick()) {
			return false;
		}
		try {
			active.ring().onPick().accept(active.ring().places().get(place));
			return true;
		}
		catch (RuntimeException error) {
			logOnce(active.owner(), "pick", error);
			return false;
		}
	}

	public static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(PROVIDERS.keySet());
	}

	/** Takes a provider off again (the game tests' own); false when none was registered for the owner. */
	@ApiStatus.Internal
	public static synchronized boolean unregister(ResourceLocation owner) {
		if (PROVIDERS.remove(owner) == null) {
			return false;
		}
		publishSnapshot();
		synchronized (REPORTED) {
			REPORTED.removeIf(reported -> reported.startsWith(owner + "/"));
		}
		return true;
	}

	private static void logOnce(ResourceLocation owner, String phase, RuntimeException error) {
		boolean first;
		synchronized (REPORTED) {
			first = REPORTED.add(owner + "/" + phase);
		}
		if (first) {
			JojoMod.getLogger().error("Selection wheel ring provider {} failed during {}.", owner, phase, error);
		}
	}

	private static void publishSnapshot() {
		List<Registration> registrations = new ArrayList<>(PROVIDERS.values());
		registrations.sort(Comparator.<Registration>comparingInt(Registration::priority).reversed().thenComparing(Registration::owner));
		snapshot = List.copyOf(registrations);
	}

	/** The ring the wheel shows and the provider that gave it. */
	public record Active(ResourceLocation owner, SelectionWheelRing ring) {}

	private record Registration(ResourceLocation owner, int priority, SelectionWheelRingProvider provider) {}
}
