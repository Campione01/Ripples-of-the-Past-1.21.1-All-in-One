package rotp.core.api.control;

import java.util.List;
import java.util.OptionalInt;

import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Grant;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.control.PlayerSteering.Wish;

import net.minecraft.resources.ResourceLocation;

public final class PlayerSteeringSmokeTest {
	private static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("rotp_test", "steering");

	private PlayerSteeringSmokeTest() {}

	public static void run() {
		check(Claim.full(SOURCE, null, 1, 0, true, false).isFull(), "a full claim is not full");
		check(!Claim.bending(SOURCE, null, 0.35F, true).isFull(), "a bending claim is full");
		for (Runnable wrong : List.<Runnable>of(
				() -> Claim.full(SOURCE, null, 0, 0, false, false),
				() -> Claim.full(SOURCE, null, 1, -1, false, false),
				() -> Claim.bending(SOURCE, null, 0, false),
				() -> Claim.bending(SOURCE, null, 1, false),
				() -> Claim.bending(SOURCE, null, 1.01F, false),
				() -> Claim.bending(SOURCE, null, Float.NaN, false),
				() -> new Claim(SOURCE, null, 0.5F, 0, 1, false, false),
				() -> new Claim(SOURCE, null, 0.5F, 0, 0, true, false),
				() -> new Claim(SOURCE, null, 0.5F, -1, 0, false, false))) {
			refused("a claim that cannot be kept", wrong);
		}

		Aim ahead = Aim.direction(-725, -90);
		new Aim(725, 90, OptionalInt.of(3), 1);
		new Wish(ahead, 0, 0, 1, -1, 0, 0, true, true, true);
		new Wish(ahead, 180, 1, -1, 1, 1, 2, false, false, false);
		for (Runnable wrong : List.<Runnable>of(
				() -> Aim.direction(Float.NaN, 0),
				() -> Aim.direction(Float.POSITIVE_INFINITY, 0),
				() -> Aim.direction(0, 91),
				() -> new Aim(0, 0, OptionalInt.of(3), 1.01F),
				() -> new Wish(ahead, -1, 0, 0, 0, 0, 0, false, false, false),
				() -> new Wish(ahead, 0, 1.01F, 0, 0, 0, 0, false, false, false),
				() -> new Wish(ahead, 0, 0, 1.01F, 0, 0, 0, false, false, false),
				() -> new Wish(ahead, 0, 0, 0, -1.01F, 0, 0, false, false, false),
				() -> new Wish(ahead, 0, 0, 0, 0, 1.01F, 0, false, false, false),
				() -> new Wish(ahead, 0, 0, 0, 0, Float.NaN, 0, false, false, false),
				() -> new Wish(ahead, 0, 0, 0, 0, 0, -1, false, false, false))) {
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
