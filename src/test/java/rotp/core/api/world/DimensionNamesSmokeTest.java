package rotp.core.api.world;

import java.util.Set;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

/** What a dimension is called: whose words, and what a dimension nobody names reads as. */
public final class DimensionNamesSmokeTest {
	private DimensionNamesSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		check(key("minecraft:the_nether", Set.of("dimension.minecraft.the_nether")).equals("jojo_ripples.lifeforms.dimension.minecraft.the_nether"),
				"the base game's dimensions keep the core's words, whatever another mod writes under the bare key");
		check(key("twilightforest:forest/deep", Set.of("dimension.twilightforest.forest.deep", "twilightforest.dimension.forest.deep"))
				.equals("dimension.twilightforest.forest.deep"), "an add-on's own key comes first, a dot for each slash");
		check(key("rotp_d4c:parallel_world", Set.of("rotp_d4c.dimension.parallel_world")).equals("rotp_d4c.dimension.parallel_world"),
				"the other order of the words is understood");
		check(key("some_mod:lab", Set.of()).equals("dimension.some_mod.lab"), "one nobody names asks for the common key");

		check(DimensionNames.words("deep_dark/lab-2").equals("Deep Dark Lab 2"), "a path as words: " + DimensionNames.words("deep_dark/lab-2"));
		check(DimensionNames.words("___").equals("___"), "a path with no word in it stays itself");
		Component named = DimensionNames.withMod(id("some_mod:deep/lab"), "dimension.some_mod.deep.lab", DimensionNames::words);
		check(named.getContents() instanceof TranslatableContents words && words.getKey().equals("dimension.some_mod.deep.lab")
				&& "Some Mod Deep Lab".equals(words.getFallback()), "with its mod in front, for one nobody names: " + named);
	}

	private static String key(String dimension, Set<String> known) {
		return DimensionNames.key(id(dimension), known::contains);
	}

	private static ResourceLocation id(String id) {
		return ResourceLocation.parse(id);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
