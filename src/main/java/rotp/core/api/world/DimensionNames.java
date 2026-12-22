package rotp.core.api.world;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import rotp.core.core.JojoMod;

import net.minecraft.Util;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/**
 * What a dimension is called, on both sides, never its id. The three of the base game have the core's words. An add-on names
 * its own in its language files, as {@code dimension.<mod id>.<path>} with a dot for each slash of the path; a mod that writes
 * {@code <mod id>.dimension.<path>} is understood too. A dimension nobody names reads as the words of its path.
 */
public final class DimensionNames {
	private static final String CORE = JojoMod.MOD_ID + ".lifeforms.dimension.";
	private static final Set<ResourceLocation> BASE_GAME = Set.of(ResourceLocation.withDefaultNamespace("overworld"),
			ResourceLocation.withDefaultNamespace("the_nether"), ResourceLocation.withDefaultNamespace("the_end"));

	private DimensionNames() {}

	public static Component of(ResourceLocation dimension) {
		return Component.translatableWithFallback(key(dimension), words(dimension.getPath()));
	}

	/** As {@link #of}, but one nobody names has its mod's name in front, for a text whose reader cannot look its mod up. */
	public static Component withMod(ResourceLocation dimension) {
		return withMod(dimension, key(dimension), DimensionNames::modName);
	}

	static Component withMod(ResourceLocation dimension, String key, Function<String, String> modNames) {
		return Component.translatableWithFallback(key, modNames.apply(dimension.getNamespace()) + " " + words(dimension.getPath()));
	}

	/** The translation key of its name; the first of the two when neither is known here. */
	public static String key(ResourceLocation dimension) {
		return key(dimension, Language.getInstance()::has);
	}

	static String key(ResourceLocation dimension, Predicate<String> known) {
		String path = dimension.getPath().replace('/', '.');
		if (BASE_GAME.contains(dimension)) {
			return CORE + dimension.getNamespace() + "." + path;
		}
		String common = Util.makeDescriptionId("dimension", dimension);
		String other = dimension.getNamespace() + ".dimension." + path;
		return List.of(common, other).stream().filter(known).findFirst().orElse(common);
	}

	/** An id's path or namespace as capitalised words: {@code deep_dark/lab} reads "Deep Dark Lab". */
	public static String words(String id) {
		StringBuilder words = new StringBuilder(id.length());
		for (String word : id.split("[^A-Za-z0-9]+")) {
			if (!word.isEmpty()) {
				words.append(words.isEmpty() ? "" : " ")
						.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
			}
		}
		return words.isEmpty() ? id : words.toString();
	}

	private static String modName(String namespace) {
		ModList mods = ModList.get();
		return mods == null ? words(namespace) : mods.getModContainerById(namespace)
				.map(mod -> mod.getModInfo().getDisplayName()).orElseGet(() -> words(namespace));
	}
}
