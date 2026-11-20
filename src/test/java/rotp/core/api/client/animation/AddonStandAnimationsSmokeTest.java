package rotp.core.api.client.animation;

import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;

import net.minecraft.resources.ResourceLocation;

public final class AddonStandAnimationsSmokeTest {
	private AddonStandAnimationsSmokeTest() {}

	public static void run() {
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

		StandAnimationState state = new StandAnimationState(id("rotp_test", "stand_moves"), "self_stab", 37.5F);
		check(state.animationSet().equals(id("rotp_test", "stand_moves")), "animation set id changed");
		check("self_stab".equals(state.animation()), "animation name changed");
		check(state.timeInTicks() == 37.5F, "animation time changed");

		check(rejected(() -> new StandAnimationState(id("rotp_test", "stand_moves"), "self_stab", Float.NaN)),
				"non-finite Stand animation time was accepted");
		check(rejected(() -> new StandAnimationState(id("rotp_test", "stand_moves"), "self_stab", -1.0F)),
				"negative Stand animation time was accepted");
		check(rejected(() -> new StandAnimationState(id("rotp_test", "stand_moves"), " ", 0.0F)),
				"blank Stand animation name was accepted");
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
