package rotp.core.api.client.animation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Lets an add-on pose a Stand entity, a core Stand included, with a clip from its own animation file
 * ({@code assets/<namespace>/animations/<path>.animation.json}) instead of the clips of the Stand's skin.
 *
 * <p>Each frame, before the Stand's pose is worked out, the core asks the providers in order: higher priorities first,
 * the provider id as a deterministic tie-breaker. The first request whose clip this client can play takes precedence
 * over every other pose of that Stand for the frame (its action, summon, idle and the poses its user's actions give
 * it); a request whose animation set or clip is missing here, or whose name selects no variant, is passed over for the
 * next provider's, and when none is playable the Stand takes its own pose. A clip name ending in a number selects that
 * variant as for the core's own clips ({@code strike2} is the second {@code strike}); {@code strike0} or a number past
 * the int range selects none.</p>
 *
 * <p>Providers are asked on the render thread, for every tracked Stand, every frame, before culling: they must be cheap
 * queries with no side effects on the game. Returning null releases the Stand at once; the core keeps nothing between
 * frames, so a provider owns its pose's lifetime (when it starts, which Stand entity it means, when it ends). A provider
 * that throws is skipped for that frame; its failures are logged at the 1st, 2nd, 4th, 8th... occurrence only. Register
 * during client setup; a later registration is published safely but is meant for tests.</p>
 *
 * <p>Feature flag: {@link rotp.core.api.RotpAddonApi#FEATURE_ADDON_STAND_ANIMATIONS_V1}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class AddonStandAnimations {
	private static final Map<ResourceLocation, Entry> PROVIDERS = new HashMap<>();
	private static volatile List<Entry> orderedProviders = List.of();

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
		sorted.sort(Comparator.comparingInt((Entry sortedEntry) -> sortedEntry.priority).reversed()
				.thenComparing(sortedEntry -> sortedEntry.id.toString()));
		orderedProviders = List.copyOf(sorted);
	}

	/**
	 * The core's question each frame: the first provider request that {@code playable} turns into something to play
	 * (the clip, found in this client's animation files), or null for the Stand's own pose.
	 */
	@ApiStatus.Internal
	@Nullable
	public static <T> T resolve(StandEntity stand, float partialTick,
			Function<? super StandAnimationState, ? extends T> playable) {
		for (Entry entry : orderedProviders) {
			StandAnimationState state;
			try {
				state = entry.provider.resolve(stand, partialTick);
			}
			catch (RuntimeException exception) {
				entry.failed(exception);
				continue;
			}
			if (state != null) {
				T toPlay = playable.apply(state);
				if (toPlay != null) {
					return toPlay;
				}
			}
		}
		return null;
	}

	/** Provider ids in the order they are asked. */
	static List<ResourceLocation> order() {
		return orderedProviders.stream().map(entry -> entry.id).toList();
	}

	/** How often a provider threw, and how many of those were logged. */
	static int[] failures(ResourceLocation providerId) {
		Entry entry = PROVIDERS.get(providerId);
		return entry != null ? new int[] { entry.failures, entry.loggedFailures } : new int[] { 0, 0 };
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
		/** Render thread, every frame: the clip this provider wants on the Stand now, or null to leave it alone. */
		@Nullable
		StandAnimationState resolve(StandEntity stand, float partialTick);
	}

	// failure counts are touched by the render thread only
	private static final class Entry {
		final ResourceLocation id;
		final int priority;
		final StandAnimationProvider provider;
		int failures;
		int loggedFailures;

		Entry(ResourceLocation id, int priority, StandAnimationProvider provider) {
			this.id = id;
			this.priority = priority;
			this.provider = provider;
		}

		void failed(RuntimeException exception) {
			if (failures == Integer.MAX_VALUE) {
				return;
			}
			int count = ++failures;
			if (count == 1) {
				loggedFailures++;
				JojoMod.getLogger().error("Addon Stand animation provider {} failed; it is passed over while it fails, "
						+ "and only its 2nd, 4th, 8th... failure is logged again", id, exception);
			}
			else if ((count & (count - 1)) == 0) {
				loggedFailures++;
				JojoMod.getLogger().error("Addon Stand animation provider {} has failed {} times; the latest: {}", id,
						count, exception.toString());
			}
		}
	}

	private AddonStandAnimations() {}
}
