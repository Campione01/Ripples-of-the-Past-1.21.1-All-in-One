package rotp.core.api.client.animation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Lets an add-on pose a Stand entity, a core Stand included, with a clip from its own animation file
 * ({@code assets/<namespace>/animations/<path>.animation.json}) instead of the clips of the Stand's skin.
 *
 * <p>A resolved state takes precedence over every other pose of that Stand (its action, summon, idle and the poses
 * its user's actions give it) for the frame. Higher priorities run first, with the provider id as a deterministic
 * tie-breaker; the first non-null state wins. A provider that throws is logged and skipped. A state whose clip
 * cannot be found leaves the Stand to its usual pose. Feature flag:
 * {@link rotp.core.api.RotpAddonApi#FEATURE_ADDON_STAND_ANIMATIONS_V1}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class AddonStandAnimations {
	private static final Map<ResourceLocation, Entry> PROVIDERS = new HashMap<>();
	private static List<Entry> orderedProviders = List.of();

	public static void register(ResourceLocation providerId, StandAnimationProvider provider) {
		register(providerId, 0, provider);
	}

	public static synchronized void register(ResourceLocation providerId, int priority,
			StandAnimationProvider provider) {
		Objects.requireNonNull(providerId, "providerId");
		Objects.requireNonNull(provider, "provider");
		Entry entry = new Entry(providerId, priority, provider);
		if (PROVIDERS.putIfAbsent(providerId, entry) != null) {
			throw new IllegalArgumentException("Stand animation provider is already registered: " + providerId);
		}
		ArrayList<Entry> sorted = new ArrayList<>(PROVIDERS.values());
		sorted.sort(Comparator.comparingInt(Entry::priority).reversed()
				.thenComparing(entryToSort -> entryToSort.id().toString()));
		orderedProviders = List.copyOf(sorted);
	}

	@Nullable
	public static StandAnimationState resolve(StandEntity stand, float partialTick) {
		Objects.requireNonNull(stand, "stand");
		for (Entry entry : orderedProviders) {
			try {
				StandAnimationState state = entry.provider().resolve(stand, partialTick);
				if (state != null) {
					return state;
				}
			}
			catch (RuntimeException exception) {
				JojoMod.getLogger().error("Addon Stand animation provider {} failed", entry.id(), exception);
			}
		}
		return null;
	}

	/**
	 * @param animationSet the animation file's id, e.g. {@code my_addon:my_stand_moves} for
	 *                     {@code assets/my_addon/animations/my_stand_moves.animation.json}
	 * @param animation    the clip's name in that file
	 * @param timeInTicks  how far into the clip the Stand is, partial tick included
	 */
	public record StandAnimationState(ResourceLocation animationSet, String animation, float timeInTicks) {
		public StandAnimationState {
			Objects.requireNonNull(animationSet, "animationSet");
			Objects.requireNonNull(animation, "animation");
			if (animation.isBlank()) {
				throw new IllegalArgumentException("animation must not be blank");
			}
			if (!Float.isFinite(timeInTicks) || timeInTicks < 0.0F) {
				throw new IllegalArgumentException("timeInTicks must be finite and non-negative");
			}
		}
	}

	@FunctionalInterface
	public interface StandAnimationProvider {
		@Nullable
		StandAnimationState resolve(StandEntity stand, float partialTick);
	}

	private record Entry(ResourceLocation id, int priority, StandAnimationProvider provider) {}

	private AddonStandAnimations() {}
}
