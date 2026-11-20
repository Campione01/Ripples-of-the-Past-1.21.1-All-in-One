package rotp.core.api.client.render;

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
 * Lets an add-on choose, per Stand entity, which loaded Stand skin draws and poses it: a Stand whose look changes with
 * its state (Tusk's four ACTs, one Stand type) can show a different model, texture and clip set for each state.
 *
 * <p>Which skin a Stand entity shows ({@code StandSkinsLoader.getSkin(StandEntity)}), in this order:</p>
 * <ol>
 * <li>the user's selected skin, when it is loaded for the entity's own Stand type (the providers are not asked);</li>
 * <li>the first provider's skin id that names a loaded skin;</li>
 * <li>the Stand type's default skin.</li>
 * </ol>
 * <p>A provider returns the id of a loaded skin, or null to let the next provider and then the default decide. The
 * skin may belong to any Stand id. A skin whose {@code stand_type} is not a registered Stand never appears in a skin
 * menu, so an add-on can ship hidden skins this way, one per state; such a skin keys its own models, textures and
 * clips to its own {@code stand_type} path, and the consuming Stand's renderer and model class draw it (each renderer
 * builds its own model from it). A hidden skin with no default skin of its own falls back to nothing: the renderer
 * then draws its missing-skin model and sounds play unreplaced.</p>
 *
 * <p>What follows a provider's choice: the Stand renderer (model, texture, render scale, glow), the per-frame pose
 * (clips, summon clip, head-look limit) and the looping barrage cry (StandCrySoundHandler: its sound event and sample
 * files, one effective skin per sample). What does not: one-shot sounds and every other sound the core resolves from
 * the entity's Stand type and synced selected skin id (ClientsideSoundsHelper.withStandSkin, the sound-instance skin
 * remap), and the power-based lookups of HUDs and menus (they describe the Stand type, not one entity).</p>
 *
 * <p>The core asks the providers in order: higher priorities first, the provider id as a deterministic tie-breaker.
 * An unknown id is passed over and logged at its 1st, 2nd, 4th, 8th... occurrence per provider. A provider that throws
 * a {@link RuntimeException} is passed over and logged the same way; an {@link Error} (a missing optional class's
 * NoClassDefFoundError included) is not caught, so a provider must check its optional dependencies itself. Providers
 * are asked on the client thread, several times a frame for every Stand drawn: they must be cheap type and state
 * checks returning prebuilt ids, with no side effects. A provider that asks for a Stand entity's skin itself gets the
 * normal lookup (the providers are not asked again inside it). With no provider registered the lookup is the plain
 * selected-or-default one. Register from a client-only setup subscriber; a later registration is published safely but
 * is meant for tests.</p>
 *
 * <p>Feature flag: {@link rotp.core.api.RotpAddonApi#FEATURE_STAND_SKIN_OVERRIDES_V1}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class StandSkinOverrides {
	private static final Map<ResourceLocation, Entry> PROVIDERS = new HashMap<>();
	private static volatile List<Entry> orderedProviders = List.of();
	private static boolean resolving;

	public static void register(ResourceLocation providerId, StandSkinProvider provider) {
		register(providerId, 0, provider);
	}

	public static synchronized void register(ResourceLocation providerId, int priority, StandSkinProvider provider) {
		Objects.requireNonNull(providerId, "providerId");
		Objects.requireNonNull(provider, "provider");
		Entry entry = new Entry(providerId, priority, provider);
		if (PROVIDERS.putIfAbsent(providerId, entry) != null) {
			throw new IllegalArgumentException("Stand skin provider is already registered: " + providerId);
		}
		ArrayList<Entry> sorted = new ArrayList<>(PROVIDERS.values());
		sorted.sort(Comparator.comparingInt((Entry sortedEntry) -> sortedEntry.priority).reversed()
				.thenComparing(sortedEntry -> sortedEntry.id.toString()));
		orderedProviders = List.copyOf(sorted);
	}

	/** Whether any provider is registered; without one the loader keeps its plain lookup. */
	@ApiStatus.Internal
	public static boolean hasProviders() {
		return !orderedProviders.isEmpty();
	}

	/**
	 * The loader's question: the first provider skin id that {@code loadedSkin} finds, or null for the normal lookup.
	 * Inside a provider's own skin lookup the answer is null.
	 */
	@ApiStatus.Internal
	@Nullable
	public static <T> T resolve(StandEntity stand, Function<? super ResourceLocation, ? extends T> loadedSkin) {
		List<Entry> providers = orderedProviders;
		if (providers.isEmpty() || resolving) {
			return null;
		}
		resolving = true;
		try {
			for (Entry entry : providers) {
				ResourceLocation skinId;
				try {
					skinId = entry.provider.skinFor(stand);
				}
				catch (RuntimeException exception) {
					entry.failed(exception);
					continue;
				}
				if (skinId != null) {
					T skin = loadedSkin.apply(skinId);
					if (skin != null) {
						return skin;
					}
					entry.missing(skinId);
				}
			}
			return null;
		}
		finally {
			resolving = false;
		}
	}

	/** Provider ids in the order they are asked. */
	static List<ResourceLocation> order() {
		return orderedProviders.stream().map(entry -> entry.id).toList();
	}

	/** How often a provider threw, how many of those were logged, how often it named an unknown skin, and how many of those were logged. */
	static int[] problems(ResourceLocation providerId) {
		Entry entry = PROVIDERS.get(providerId);
		return entry != null
				? new int[] { entry.failures, entry.loggedFailures, entry.missing, entry.loggedMissing }
				: new int[] { 0, 0, 0, 0 };
	}

	@FunctionalInterface
	public interface StandSkinProvider {
		/** Client thread, several times a frame: the id of the skin this Stand should show now, or null to leave it alone. */
		@Nullable
		ResourceLocation skinFor(StandEntity stand);
	}

	// the counters are touched by the client thread only
	private static final class Entry {
		final ResourceLocation id;
		final int priority;
		final StandSkinProvider provider;
		int failures;
		int loggedFailures;
		int missing;
		int loggedMissing;

		Entry(ResourceLocation id, int priority, StandSkinProvider provider) {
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
				JojoMod.getLogger().error("Stand skin provider {} failed; it is passed over while it fails, "
						+ "and only its 2nd, 4th, 8th... failure is logged again", id, exception);
			}
			else if ((count & (count - 1)) == 0) {
				loggedFailures++;
				JojoMod.getLogger().error("Stand skin provider {} has failed {} times; the latest: {}", id, count,
						exception.toString());
			}
		}

		void missing(ResourceLocation skinId) {
			if (missing == Integer.MAX_VALUE) {
				return;
			}
			int count = ++missing;
			if ((count & (count - 1)) == 0) {
				loggedMissing++;
				JojoMod.getLogger().warn("Stand skin provider {} named skin {}, which is not loaded; it is passed over "
						+ "(occurrence {}, logged at the 1st, 2nd, 4th, 8th...)", id, skinId, count);
			}
		}
	}

	private StandSkinOverrides() {}
}
