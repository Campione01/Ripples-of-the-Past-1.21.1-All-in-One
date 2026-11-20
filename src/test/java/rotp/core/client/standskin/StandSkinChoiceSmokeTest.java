package rotp.core.client.standskin;

import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

import net.minecraft.resources.ResourceLocation;

/**
 * The order in which a Stand entity's skin is chosen (StandSkinsLoader.getSkin(StandEntity), through StandSkinChoice):
 * the user's selected skin when it is loaded for the Stand's type, then a provider's skin, then the type's default
 * skin; a selected skin this client lacks lets the provider decide. The loaded skins are a map here, keyed by
 * "stand|skin".
 */
public final class StandSkinChoiceSmokeTest {
	private static final ResourceLocation STAND = id("rotp_test", "form_stand");
	private static final ResourceLocation PICKED = id("rotp_test", "form_stand_gold");
	private static final ResourceLocation MISSING = id("rotp_test", "form_stand_absent");
	private static final Map<String, String> LOADED = Map.of(
			STAND + "|" + STAND, "default",
			STAND + "|" + PICKED, "picked");
	private static final BiFunction<ResourceLocation, ResourceLocation, String> LOADED_FOR_STAND =
			(stand, skin) -> LOADED.get(stand + "|" + skin);

	private StandSkinChoiceSmokeTest() {}

	public static void run() {
		int[] asked = { 0 };
		check("default".equals(StandSkinChoice.choose(STAND, Optional.empty(), LOADED_FOR_STAND, () -> null)),
				"with no selection and no provider skin the default skin was not chosen");
		check("form".equals(StandSkinChoice.choose(STAND, Optional.empty(), LOADED_FOR_STAND, () -> "form")),
				"with no selection the provider's skin did not replace the default skin");
		check("picked".equals(StandSkinChoice.choose(STAND, Optional.of(PICKED), LOADED_FOR_STAND, () -> {
			asked[0]++;
			return "form";
		})), "the user's own loaded skin did not win over the provider's");
		check(asked[0] == 0, "the providers were asked although the user's own skin is loaded");
		check("form".equals(StandSkinChoice.choose(STAND, Optional.of(MISSING), LOADED_FOR_STAND, () -> "form")),
				"a selected skin this client lacks did not leave the choice to the provider");
		check("default".equals(StandSkinChoice.choose(STAND, Optional.of(MISSING), LOADED_FOR_STAND, () -> null)),
				"a selected skin this client lacks did not fall back to the default skin");
		check(StandSkinChoice.choose(null, Optional.of(PICKED), LOADED_FOR_STAND, () -> "form") == null,
				"an entity with no Stand type got a skin");
	}

	private static ResourceLocation id(String namespace, String path) {
		return ResourceLocation.fromNamespaceAndPath(namespace, path);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
