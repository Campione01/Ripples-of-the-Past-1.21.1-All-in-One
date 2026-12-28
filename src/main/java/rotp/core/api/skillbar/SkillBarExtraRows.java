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

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Owner-keyed rows the add-ons put on the core's skill bar, for powers the player may have without any power of the core
 * (an add-on's form, for one). Register from the client setup.
 *
 * <p>The bar shows one such row at a time: among the providers that answer, the highest priority wins, equal priorities in
 * the order of their owner IDs. The row sits under the player's own rows and is selected and used with the ability bar's
 * keys: with no row of the player's own on those keys it is the bar's only row; beside one, the number keys go on counting
 * from the player's row into this one and the scroll runs through both, and the use key acts on the row the player picked
 * last. No key of its own, and a Stand that takes the mouse buttons keeps them. A row that joins the Stand's bar
 * ({@link SkillBarExtraRow#joined}) is chosen and used in the same way. A provider that fails is logged once and left out.</p>
 */
public final class SkillBarExtraRows {
	public static final int DEFAULT_PRIORITY = 0;

	private static final Map<ResourceLocation, Registration> PROVIDERS = new LinkedHashMap<>();
	private static final Set<String> REPORTED = new HashSet<>();
	private static volatile List<Registration> snapshot = List.of();

	private SkillBarExtraRows() {}

	public static void register(ResourceLocation owner, SkillBarExtraRowProvider provider) {
		register(owner, DEFAULT_PRIORITY, provider);
	}

	public static synchronized void register(ResourceLocation owner, int priority, SkillBarExtraRowProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, new Registration(owner, priority, provider)) != null) {
			throw new IllegalStateException("Duplicate skill bar row provider: " + owner);
		}
		publishSnapshot();
	}

	/** The row the bar shows for the player now, with its owner; null for none. */
	@ApiStatus.Internal
	@Nullable
	public static Active resolve(@Nullable Player player) {
		if (player == null) {
			return null;
		}
		for (Registration registration : snapshot) {
			try {
				SkillBarExtraRow row = registration.provider().row(player);
				if (row != null) {
					return new Active(registration.owner(), row);
				}
			}
			catch (RuntimeException error) {
				logOnce(registration.owner(), "row", error);
			}
		}
		return null;
	}

	/** Uses a slot of the row: its callback runs only while the slot is usable. Whether it ran. */
	@ApiStatus.Internal
	public static boolean press(Active active, int slot) {
		if (slot < 0 || slot >= active.row().slots().size()) {
			return false;
		}
		SkillBarExtraRow.Slot pressed = active.row().slots().get(slot);
		if (!pressed.usable()) {
			return false;
		}
		try {
			pressed.onPress().run();
			return true;
		}
		catch (RuntimeException error) {
			logOnce(active.owner(), "press", error);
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
			JojoMod.getLogger().error("Skill bar row provider {} failed during {}; its row is left out.", owner, phase, error);
		}
	}

	private static void publishSnapshot() {
		List<Registration> registrations = new ArrayList<>(PROVIDERS.values());
		registrations.sort(Comparator.<Registration>comparingInt(Registration::priority).reversed().thenComparing(Registration::owner));
		snapshot = List.copyOf(registrations);
	}

	/** The row the bar shows and the provider that gave it. */
	public record Active(ResourceLocation owner, SkillBarExtraRow row) {}

	private record Registration(ResourceLocation owner, int priority, SkillBarExtraRowProvider provider) {}
}
