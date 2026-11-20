package rotp.core.api.client.animation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;

import net.minecraft.resources.ResourceLocation;

/**
 * The add-on Stand clip providers as the core asks them each frame: their order (priority, then id), the first request
 * this client can play winning, unplayable and failing providers passed over, the Stand's own pose when none is
 * playable or every provider lets go, and a failing provider's log kept short. The stand is null here: the test's
 * providers do not look at it.
 */
public final class AddonStandAnimationsSmokeTest {
	private static final ResourceLocation SET = id("rotp_test", "stand_moves");
	private static int scene;
	private static int asked;

	private AddonStandAnimationsSmokeTest() {}

	public static void run() {
		registrationAndValidation();
		arbitration();
		aFailingProviderIsLoggedSparingly();
	}

	private static void registrationAndValidation() {
		ResourceLocation providerId = id("rotp_test", "stand_pose");
		AddonStandAnimations.register(providerId, 10, (stand, partialTick) -> null);

		boolean duplicateRejected = false;
		try {
			AddonStandAnimations.register(providerId, (stand, partialTick) -> null);
		}
		catch (IllegalArgumentException expected) {
			duplicateRejected = true;
		}
		check(duplicateRejected, "duplicate Stand animation provider id was accepted");

		StandAnimationState state = new StandAnimationState(SET, "self_stab", 37.5F);
		check(state.animationSet().equals(SET), "animation set id changed");
		check("self_stab".equals(state.animation()), "animation name changed");
		check(state.timeInTicks() == 37.5F, "animation time changed");

		check(rejected(() -> new StandAnimationState(SET, "self_stab", Float.NaN)),
				"non-finite Stand animation time was accepted");
		check(rejected(() -> new StandAnimationState(SET, "self_stab", -1.0F)),
				"negative Stand animation time was accepted");
		check(rejected(() -> new StandAnimationState(SET, " ", 0.0F)),
				"blank Stand animation name was accepted");
	}

	private static void arbitration() {
		ResourceLocation thrower = id("rotp_test", "thrower");
		ResourceLocation high = id("rotp_test", "high");
		ResourceLocation aTie = id("rotp_test", "a_tie");
		ResourceLocation zTie = id("rotp_test", "z_tie");
		// registered out of order: the order comes from priority, then id
		AddonStandAnimations.register(zTie, 5, (stand, partialTick) -> {
			asked++;
			return scene == 1 ? new StandAnimationState(SET, "z_tie", partialTick) : null;
		});
		AddonStandAnimations.register(aTie, 5, (stand, partialTick) -> scene == 1
				? new StandAnimationState(SET, "a_tie", partialTick) : null);
		AddonStandAnimations.register(high, 20, (stand, partialTick) -> scene == 1
				? new StandAnimationState(SET, "high", partialTick) : null);
		AddonStandAnimations.register(thrower, 30, (stand, partialTick) -> {
			if (scene == 1) {
				throw new IllegalStateException("test provider failing on purpose");
			}
			return null;
		});
		List<ResourceLocation> order = AddonStandAnimations.order();
		check(order.indexOf(thrower) < order.indexOf(high)
				&& order.indexOf(high) < order.indexOf(id("rotp_test", "stand_pose"))
				&& order.indexOf(id("rotp_test", "stand_pose")) < order.indexOf(aTie)
				&& order.indexOf(aTie) < order.indexOf(zTie),
				"providers are not asked by priority, then id: " + order);

		Set<String> playable = new HashSet<>(Set.of("high", "a_tie", "z_tie"));
		Function<StandAnimationState, String> lookup = state -> playable.contains(state.animation())
				? state.animation() + "@" + state.timeInTicks() : null;

		scene = 0;
		check(AddonStandAnimations.resolve(null, 0.5F, lookup) == null,
				"with every provider abstaining the Stand did not keep its own pose");

		scene = 1;
		asked = 0;
		check("high@0.5".equals(AddonStandAnimations.resolve(null, 0.5F, lookup)),
				"the highest playable request did not win over a failing provider and lower ones");
		check(asked == 0, "a provider below the winning one was still asked");

		playable.remove("high");
		check("a_tie@0.25".equals(AddonStandAnimations.resolve(null, 0.25F, lookup)),
				"an unplayable request (missing clip) masked the next provider's playable one, or the id tie-break changed");

		playable.remove("a_tie");
		check("z_tie@0.25".equals(AddonStandAnimations.resolve(null, 0.25F, lookup)),
				"the lowest playable request was not found after two unplayable ones");

		playable.remove("z_tie");
		check(AddonStandAnimations.resolve(null, 0.25F, lookup) == null,
				"with no playable request the Stand did not take its own pose");

		playable.addAll(Set.of("high", "a_tie", "z_tie"));
		scene = 0;
		check(AddonStandAnimations.resolve(null, 0.25F, lookup) == null,
				"a provider letting go did not release the Stand at once");

		ResourceLocation late = id("rotp_test", "late");
		AddonStandAnimations.register(late, 40, (stand, partialTick) -> scene == 1
				? new StandAnimationState(SET, "late", partialTick) : null);
		playable.add("late");
		scene = 1;
		check("late@0.75".equals(AddonStandAnimations.resolve(null, 0.75F, lookup)),
				"a provider registered after the first frames was not asked first by its priority");
		scene = 0;
		// asked on the 4 frames it ranked first among the asked; not once the late provider above it won
		check(AddonStandAnimations.failures(thrower)[0] == 4,
				"the failing provider was not passed over on exactly its 4 frames: " + AddonStandAnimations.failures(thrower)[0]);
	}

	private static void aFailingProviderIsLoggedSparingly() {
		ResourceLocation noisy = id("rotp_test", "noisy");
		AddonStandAnimations.register(noisy, 50, (stand, partialTick) -> {
			if (scene == 2) {
				throw new IllegalStateException("test provider failing every frame on purpose");
			}
			return null;
		});
		scene = 2;
		for (int frame = 0; frame < 100; frame++) {
			check(AddonStandAnimations.resolve(null, 0.0F, state -> "unexpected") == null,
					"a failing provider's frame did not fall back to the Stand's own pose");
		}
		scene = 0;
		int[] counts = AddonStandAnimations.failures(noisy);
		check(counts[0] == 100, "100 failures were counted as " + counts[0]);
		// the 1st, 2nd, 4th, 8th, 16th, 32nd and 64th
		check(counts[1] == 7, "100 failures were logged " + counts[1] + " times, not 7");
	}

	private static boolean rejected(Runnable construction) {
		try {
			construction.run();
			return false;
		}
		catch (IllegalArgumentException expected) {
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
