package rotp.core.api.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Two settings for how rare a structure is. Its structure set takes them with the placement type
 * {@code jojo_ripples:configured_spread}: the fields of {@code minecraft:random_spread}, and the id registered here as
 * {@code settings}. The spacing and separation in the file count until the player changes one of the two settings, so a data
 * pack, or a mod that rescales structure sets, still has its say.
 */
public final class StructureSpreadSettings {
	public static final int MAX_SPACING = 4096;

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Map<ResourceLocation, StructureSpreadSettings> REGISTERED = new ConcurrentHashMap<>();

	private final ModConfigSpec.ConfigValue<Integer> spacing;
	private final ModConfigSpec.ConfigValue<Integer> separation;

	private StructureSpreadSettings(ModConfigSpec.ConfigValue<Integer> spacing, ModConfigSpec.ConfigValue<Integer> separation) {
		this.spacing = spacing;
		this.separation = separation;
	}

	/**
	 * Call from the mod's constructor. Both settings are in chunks and are read when a world is opened; mark them
	 * {@link ModConfigSpec.Builder#worldRestart()}, so that the settings screen says so.
	 *
	 * @throws IllegalStateException if the id is already registered
	 */
	public static void register(ResourceLocation id, ModConfigSpec.ConfigValue<Integer> spacing,
			ModConfigSpec.ConfigValue<Integer> separation) {
		if (REGISTERED.putIfAbsent(id, new StructureSpreadSettings(spacing, separation)) != null) {
			throw new IllegalStateException("Duplicate structure spread settings: " + id);
		}
	}

	/** The spacing and separation a world opened now has, for a structure set whose file holds the given two. */
	@ApiStatus.Internal
	public static Spread resolve(ResourceLocation id, int fileSpacing, int fileSeparation) {
		StructureSpreadSettings settings = REGISTERED.get(id);
		if (settings == null) {
			LOGGER.warn("No structure spread settings are registered as {}; the structure set's own numbers are used", id);
			return Spread.of(fileSpacing, fileSeparation);
		}
		// getRaw: get() keeps a world-restart value until the whole game restarts, so the next world would miss a change
		int spacing = settings.spacing.getRaw();
		int separation = settings.separation.getRaw();
		return spacing == settings.spacing.getDefault() && separation == settings.separation.getDefault()
				? Spread.of(fileSpacing, fileSeparation) : Spread.of(spacing, separation);
	}

	/** A pair that can always be generated: vanilla fails on a separation that is not below the spacing. */
	@ApiStatus.Internal
	public record Spread(int spacing, int separation) {
		private static Spread of(int spacing, int separation) {
			int usedSpacing = Mth.clamp(spacing, 1, MAX_SPACING);
			return new Spread(usedSpacing, Mth.clamp(separation, 0, usedSpacing - 1));
		}
	}
}
