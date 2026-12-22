package rotp.core.api.control;

import java.util.List;

import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Grant;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.control.PlayerSteering.Wish;

import net.minecraft.resources.ResourceLocation;

public final class PlayerSteeringSmokeTest {
	private static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("rotp_test", "steering");

	private PlayerSteeringSmokeTest() {}

	public static void run() {
		new Claim(SOURCE, null, 1, 0, false);
		refused("a hold without an end", () -> new Claim(SOURCE, null, 0, 0, false));
		refused("a negative struggle", () -> new Claim(SOURCE, null, 1, -1, false));

		new Wish(-725, -90, 0, 1, -1, true, true, true, 0);
		new Wish(725, 90, 180, -1, 1, false, false, false, 1);
		for (Runnable wrong : List.<Runnable>of(
				() -> new Wish(Float.NaN, 0, 0, 0, 0, false, false, false, 0),
				() -> new Wish(Float.POSITIVE_INFINITY, 0, 0, 0, 0, false, false, false, 0),
				() -> new Wish(0, 91, 0, 0, 0, false, false, false, 0),
				() -> new Wish(0, 0, -1, 0, 0, false, false, false, 0),
				() -> new Wish(0, 0, 0, 1.01F, 0, false, false, false, 0),
				() -> new Wish(0, 0, 0, 0, -1.01F, false, false, false, 0),
				() -> new Wish(0, 0, 0, 0, 0, false, false, false, 1.01F),
				() -> new Wish(0, 0, 0, 0, 0, false, false, false, Float.NaN))) {
			refused("a wish out of its range", wrong);
		}

		Grant grant = Grant.refused(Refusal.IMMUNE);
		check(grant.lease() == null && grant.refusal() == Refusal.IMMUNE, "a refusal lost its reason");
		refused("a grant with neither a lease nor a reason", () -> new Grant(null, null));

		PlayerSteering.registerHolder(SOURCE, player -> false);
		try {
			PlayerSteering.registerHolder(SOURCE, player -> true);
		}
		catch (IllegalStateException expected) {
			return;
		}
		throw new AssertionError("a second holder took the name of the first");
	}

	private static void refused(String what, Runnable action) {
		try {
			action.run();
		}
		catch (IllegalArgumentException expected) {
			return;
		}
		throw new AssertionError(what + " was accepted");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
