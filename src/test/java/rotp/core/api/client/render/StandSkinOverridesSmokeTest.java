package rotp.core.api.client.render;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;

/**
 * The Stand skin providers as the loader asks them: their order (priority, then id), the first loaded skin winning,
 * unknown skin ids and failing providers passed over and logged at their 1st, 2nd, 4th... occurrence, the normal
 * lookup when every provider abstains, and a provider's own skin lookup answered by the normal lookup. The stand is
 * null here: the test's providers do not look at it.
 */
public final class StandSkinOverridesSmokeTest {
	private static int scene;
	private static int asked;

	private StandSkinOverridesSmokeTest() {}

	public static void run() {
		registration();
		arbitration();
		problemsAreLoggedSparingly();
		aProviderAskingForASkinGetsTheNormalLookup();
	}

	private static void registration() {
		ResourceLocation providerId = id("rotp_test", "skin_quiet");
		StandSkinOverrides.register(providerId, 10, stand -> null);
		boolean duplicateRejected = false;
		try {
			StandSkinOverrides.register(providerId, stand -> null);
		}
		catch (IllegalArgumentException expected) {
			duplicateRejected = true;
		}
		check(duplicateRejected, "a duplicate Stand skin provider id was accepted");
		check(rejected(() -> StandSkinOverrides.register(null, stand -> null)), "a null provider id was accepted");
		check(rejected(() -> StandSkinOverrides.register(id("rotp_test", "skin_null"), null)),
				"a null provider was accepted");
	}

	private static void arbitration() {
		ResourceLocation thrower = id("rotp_test", "skin_thrower");
		ResourceLocation high = id("rotp_test", "skin_high");
		ResourceLocation aTie = id("rotp_test", "skin_a_tie");
		ResourceLocation zTie = id("rotp_test", "skin_z_tie");
		// registered out of order: the order comes from priority, then id
		StandSkinOverrides.register(zTie, 5, stand -> {
			asked++;
			return scene == 1 ? id("rotp_test", "z_skin") : null;
		});
		StandSkinOverrides.register(aTie, 5, stand -> scene == 1 ? id("rotp_test", "a_skin") : null);
		StandSkinOverrides.register(high, 20, stand -> scene == 1 ? id("rotp_test", "high_skin") : null);
		StandSkinOverrides.register(thrower, 30, stand -> {
			if (scene == 1) {
				throw new IllegalStateException("test provider failing on purpose");
			}
			return null;
		});
		List<ResourceLocation> order = StandSkinOverrides.order();
		ResourceLocation quiet = id("rotp_test", "skin_quiet");
		check(order.indexOf(thrower) < order.indexOf(high)
				&& order.indexOf(high) < order.indexOf(quiet)
				&& order.indexOf(quiet) < order.indexOf(aTie)
				&& order.indexOf(aTie) < order.indexOf(zTie),
				"providers are not asked by priority, then id: " + order);

		Set<String> loaded = new HashSet<>(Set.of("high_skin", "a_skin", "z_skin"));
		Function<ResourceLocation, String> lookup = skinId -> loaded.contains(skinId.getPath())
				? "skin:" + skinId.getPath() : null;

		scene = 0;
		check(StandSkinOverrides.resolve(null, lookup) == null,
				"with every provider abstaining the normal lookup was not left to decide");

		scene = 1;
		asked = 0;
		check("skin:high_skin".equals(StandSkinOverrides.resolve(null, lookup)),
				"the highest loaded skin did not win over a failing provider and lower ones");
		check(asked == 0, "a provider below the winning one was still asked");

		loaded.remove("high_skin");
		check("skin:a_skin".equals(StandSkinOverrides.resolve(null, lookup)),
				"an unknown skin id masked the next provider's loaded one, or the id tie-break changed");

		loaded.remove("a_skin");
		check("skin:z_skin".equals(StandSkinOverrides.resolve(null, lookup)),
				"the lowest loaded skin was not found after two unknown ones");

		loaded.remove("z_skin");
		check(StandSkinOverrides.resolve(null, lookup) == null,
				"with no loaded skin named the normal lookup was not left to decide");

		check(StandSkinOverrides.problems(thrower)[0] == 4,
				"the failing provider was not passed over on exactly its 4 lookups: "
						+ StandSkinOverrides.problems(thrower)[0]);
		check(StandSkinOverrides.problems(high)[2] == 3,
				"the provider naming an unloaded skin 3 times counted " + StandSkinOverrides.problems(high)[2]);
		scene = 0;
	}

	private static void problemsAreLoggedSparingly() {
		ResourceLocation noisy = id("rotp_test", "skin_noisy");
		ResourceLocation unknown = id("rotp_test", "skin_unknown");
		StandSkinOverrides.register(noisy, 60, stand -> {
			if (scene == 2) {
				throw new IllegalStateException("test provider failing every lookup on purpose");
			}
			return null;
		});
		StandSkinOverrides.register(unknown, 50, stand -> scene == 2 ? id("rotp_test", "never_loaded") : null);
		scene = 2;
		for (int lookup = 0; lookup < 100; lookup++) {
			check(StandSkinOverrides.resolve(null, skinId -> null) == null,
					"a failing or unknown provider's lookup did not fall back to the normal lookup");
		}
		scene = 0;
		int[] failing = StandSkinOverrides.problems(noisy);
		check(failing[0] == 100, "100 failures were counted as " + failing[0]);
		// the 1st, 2nd, 4th, 8th, 16th, 32nd and 64th
		check(failing[1] == 7, "100 failures were logged " + failing[1] + " times, not 7");
		int[] missing = StandSkinOverrides.problems(unknown);
		check(missing[2] == 100, "100 unknown skin ids were counted as " + missing[2]);
		check(missing[3] == 7, "100 unknown skin ids were logged " + missing[3] + " times, not 7");
	}

	private static void aProviderAskingForASkinGetsTheNormalLookup() {
		ResourceLocation nested = id("rotp_test", "skin_nested");
		String[] inner = { "unset" };
		StandSkinOverrides.register(nested, 100, stand -> {
			if (scene != 3) {
				return null;
			}
			String nestedSkin = StandSkinOverrides.resolve(null, skinId -> "inner:" + skinId.getPath());
			inner[0] = String.valueOf((Object) nestedSkin);
			return id("rotp_test", "outer_skin");
		});
		scene = 3;
		Object outer = StandSkinOverrides.resolve(null, skinId -> "outer:" + skinId.getPath());
		scene = 0;
		check("outer:outer_skin".equals(outer), "the nesting provider's skin did not win: " + outer);
		check("null".equals(inner[0]), "a provider's own skin lookup asked the providers again: " + inner[0]);
		scene = 1;
		Object after = StandSkinOverrides.resolve(null, skinId -> "after:" + skinId.getPath());
		scene = 0;
		check("after:high_skin".equals(after), "the providers were not asked again after a nested lookup: " + after);
	}

	private static boolean rejected(Runnable registration) {
		try {
			registration.run();
			return false;
		}
		catch (IllegalArgumentException | NullPointerException expected) {
			return true;
		}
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
