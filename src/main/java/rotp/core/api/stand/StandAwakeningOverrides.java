package rotp.core.api.stand;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Overrides for random player Stand awakenings. Callbacks run on the logical server in lexicographic order of
 * their full owner IDs. The first non-null answer claims the roll. Core eligibility rules can then refuse that
 * answer. A callback can choose an enabled Stand outside the ordinary Arrow pool.
 */
public final class StandAwakeningOverrides {
	private static final Map<ResourceLocation, Entry> OVERRIDES =
			new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
	private static volatile List<Entry> ordered = List.of();

	private StandAwakeningOverrides() {}

	@FunctionalInterface
	public interface AwakeningOverride {
		/**
		 * Called once per selection. A null roll means the ordinary selection failed. Return null to pass.
		 * Callbacks should inspect the player without changing their state.
		 */
		@Nullable
		StandType choose(Player player, @Nullable StandType rolled);
	}

	public static synchronized void register(ResourceLocation owner, AwakeningOverride override) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(override, "override");
		if (OVERRIDES.putIfAbsent(owner, new Entry(owner, override)) != null) {
			throw new IllegalStateException("Duplicate Stand awakening override: " + owner);
		}
		ordered = List.copyOf(OVERRIDES.values());
	}

	@ApiStatus.Internal
	@Nullable
	public static StandType choose(Player player, @Nullable StandType rolled) {
		for (Entry entry : ordered) {
			try {
				StandType answer = entry.override().choose(player, rolled);
				if (answer != null) {
					return answer;
				}
			}
			catch (RuntimeException e) {
				JojoMod.getLogger().error("Stand awakening override {} failed.", entry.owner(), e);
			}
		}
		return null;
	}

	@ApiStatus.Internal
	public static synchronized void unregisterForTests(ResourceLocation owner) {
		OVERRIDES.remove(owner);
		ordered = List.copyOf(OVERRIDES.values());
	}

	private record Entry(ResourceLocation owner, AwakeningOverride override) {}
}
