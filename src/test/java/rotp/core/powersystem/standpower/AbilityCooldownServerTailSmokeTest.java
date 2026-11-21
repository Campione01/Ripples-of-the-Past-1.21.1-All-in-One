package rotp.core.powersystem.standpower;

public final class AbilityCooldownServerTailSmokeTest {
	private static final int BASE_TICKS = 37;

	private AbilityCooldownServerTailSmokeTest() {}

	public static void main(String[] args) {
		checkElapsedAtRate(0.5F, 74);
		checkElapsedAtRate(2.0F, 19);
		checkRestoredTail();
	}

	private static void checkElapsedAtRate(float rate, int expectedBase) {
		int base = elapsed(AbilityCooldown.startWithServerTail(BASE_TICKS, 0), rate);
		check(base == expectedBase, "Base at rate " + rate + " expired after " + base + " ticks");
		for (int tail : new int[] { 30, 60 }) {
			AbilityCooldown cooldown = AbilityCooldown.startWithServerTail(BASE_TICKS, tail);
			check(cooldown.remainingTicks() == BASE_TICKS + tail && cooldown.totalTicks() == BASE_TICKS + tail,
					"Initial cooldown lost its combined remaining or total");
			int extra = elapsed(cooldown, rate) - base;
			check(extra == tail, "Surcharge at rate " + rate + " added " + extra + " server ticks, expected " + tail);
		}
	}

	private static void checkRestoredTail() {
		AbilityCooldown cooldown = AbilityCooldown.restore(30, 67, 30);
		check(cooldown.tick(0).remainingTicks() == 29 && cooldown.tick(2).remainingTicks() == 29,
				"A restored tail must tick once regardless of the current base steps");
		check(cooldown.tick(2).totalTicks() == 67, "A restored tail lost its original total");
		AbilityCooldown plain = AbilityCooldown.restore(30, 67, 0);
		check(plain.tick(0).remainingTicks() == 30 && plain.tick(2).remainingTicks() == 28,
				"A restored ordinary cooldown changed its effective clock");
	}

	private static int elapsed(AbilityCooldown cooldown, float rate) {
		float carry = 0;
		for (int tick = 1; tick <= 300; tick++) {
			carry += rate;
			int baseSteps = (int) carry;
			carry -= baseSteps;
			cooldown = cooldown.tick(baseSteps);
			if (cooldown.remainingTicks() == 0) {
				return tick;
			}
		}
		throw new AssertionError("Cooldown did not expire by the deadline at rate " + rate);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
