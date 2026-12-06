package rotp.core.api.client.render;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Owner-keyed rules for an add-on that draws its own background in place of a time stop's (the grey world and the
 * ring spreading from its user). A rule is asked of the stop the local player is shown; where one says yes the core
 * draws none of the stop's post effect and leaves the world to the add-on's own sky and effects.
 *
 * <p>An absolute stop's background (Over Heaven's) is never replaced, whatever a rule says. Rule failures are logged
 * and count as no.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class TimeStopBackgroundOverrides {
	private static final Map<ResourceLocation, Predicate<TimeStopState.Instance>> RULES = new LinkedHashMap<>();
	private static volatile List<Map.Entry<ResourceLocation, Predicate<TimeStopState.Instance>>> rules = List.of();

	private TimeStopBackgroundOverrides() {}

	public static synchronized void register(ResourceLocation owner, Predicate<TimeStopState.Instance> rule) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(rule, "rule");
		if (RULES.putIfAbsent(owner, rule) != null) {
			throw new IllegalStateException("Duplicate time stop background override: " + owner);
		}
		rules = List.copyOf(RULES.entrySet());
	}

	@ApiStatus.Internal
	public static boolean replaces(TimeStopState.Instance stop) {
		if (stop.absolute()) {
			return false;
		}
		for (var entry : rules) {
			try {
				if (entry.getValue().test(stop)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Time stop background override {} failed.", entry.getKey(), error);
			}
		}
		return false;
	}

	static synchronized void resetForTests() {
		RULES.clear();
		rules = List.of();
	}
}
