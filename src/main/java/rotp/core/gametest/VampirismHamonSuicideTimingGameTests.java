package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;

/**
 * The Hamon breath a vampire holds on purpose, by the held key and the world's own ticks: it burns shares of the maximum
 * health, bursts the body once held to the end, and runs back when it is let go.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VampirismHamonSuicideTimingGameTests {
	private static final int HOLD_TICKS = SunburstBody.VAMPIRE.breathTicks();
	private static final float EPSILON = 0.01F;

	private VampirismHamonSuicideTimingGameTests() {}

	@GameTest(template = "empty", batch = "vampire_hamon_suicide_timing", timeoutTicks = 160)
	public static void heldBreathBurnsBySharesAndBursts(GameTestHelper helper) {
		SunburstTestVampire vampire = new SunburstTestVampire(helper);
		List<Integer> burns = new ArrayList<>();
		float[] healthBefore = { 0.0F };
		int[] ticks = { 0, -1, -1 };	// since the press; of the lock; of Hamon Spread
		vampire.onStart(() -> {
			vampire.press();
			healthBefore[0] = vampire.user.getHealth();
		});
		vampire.onEachTick(() -> {
			int tick = ++ticks[0];
			SunburstState state = SunburstState.get(vampire.user);
			float health = vampire.user.getHealth();
			if (health < healthBefore[0] && vampire.user.isAlive()) {
				burns.add(tick);
				healthBefore[0] = health;
			}
			if (ticks[2] < 0 && vampire.user.hasEffect(ModStatusEffects.HAMON_SPREAD)) {
				ticks[2] = tick;
			}
			vampire.check(vampire.user.hurtTime == 0 || vampire.death != null, "the burn hurt like a blow in tick " + tick);
			if (tick < HOLD_TICKS) {
				vampire.check(state.course() == Course.OPENING && Math.abs(state.openness() - tick / (float) HOLD_TICKS) < EPSILON,
						"tick " + tick + ": " + state.course() + " " + state.openness());
			}
			if (state.isLocked()) {
				if (ticks[1] < 0) {
					ticks[1] = tick;
				}
				vampire.check(!vampire.isActing(), "the breath went on in a burst body");
				vampire.check(ModStatusEffects.isStunned(vampire.user), "a burst body still moves");
				vampire.check(!vampire.user.hurt(vampire.user.damageSources().generic(), 1000.0F), "a burst body took a blow");
			}
			if (tick < HOLD_TICKS + SunburstState.LOCKED_TICKS + 4) {
				return;
			}
			vampire.check(burns.equals(List.of(5, 10, 15, 20, 25, 30, 35)), "burns in ticks " + burns);
			vampire.near(1.0F - healthBefore[0] / vampire.user.getMaxHealth(), SunburstBody.VAMPIRE.breathLoss(35.0F / HOLD_TICKS),
					"share burnt before the burst");
			vampire.check(ticks[1] == HOLD_TICKS && ticks[2] == 12, "locked in tick " + ticks[1] + ", Hamon Spread in " + ticks[2]);
			vampire.check(vampire.death != null && vampire.death.is(ModDamageTypes.HAMON_SUNBURST)
					&& "hamon".equals(vampire.death.getMsgId())
					&& vampire.deathTick == vampire.startTick + HOLD_TICKS + SunburstState.LOCKED_TICKS,
					"death by " + vampire.death + " " + (vampire.deathTick - vampire.startTick) + " ticks after the press");
			vampire.check(state.course() == Course.GONE && !vampire.isActing(),
					"the dead body: " + state.course() + ", acting " + vampire.isActing());
			vampire.succeed();
		});
	}

	// a batch of its own, as every test with a bursting vampire: the wave reaches the vampires of the tests beside it
	@GameTest(template = "empty", batch = "vampire_hamon_suicide_letting_go", timeoutTicks = 160)
	public static void lettingGoRunsBackAndDoesNotReset(GameTestHelper helper) {
		SunburstTestVampire vampire = new SunburstTestVampire(helper);
		int heldTicks = 24;
		int openTicks = 10;
		float opennessLeft = heldTicks / (float) HOLD_TICKS - openTicks / (float) SunburstState.RUN_BACK_TICKS;
		int secondHold = (int) Math.ceil((1.0F - opennessLeft) * HOLD_TICKS);
		int[] ticks = { 0 };
		vampire.onStart(vampire::press);
		vampire.onEachTick(() -> {
			int tick = ++ticks[0];
			SunburstState state = SunburstState.get(vampire.user);
			if (tick == heldTicks) {
				vampire.release();
			}
			else if (tick == heldTicks + 1) {
				vampire.near(1.0F - vampire.user.getHealth() / vampire.user.getMaxHealth(),
						SunburstBody.VAMPIRE.breathLoss(heldTicks / (float) HOLD_TICKS), "share burnt by the breath let go");
				vampire.check(state.course() == Course.CLOSING, "let go, but " + state.course());
			}
			else if (tick == heldTicks + openTicks) {
				vampire.near(state.openness(), opennessLeft, "openness " + openTicks + " ticks after letting go");
				vampire.press();
			}
			else if (tick == heldTicks + openTicks + secondHold - 1) {
				vampire.check(state.course() == Course.OPENING, "burst too early on the second breath: " + state.course() + " for "
						+ state.lockedTicks() + " ticks, health " + vampire.user.getHealth() + "/" + vampire.user.getMaxHealth());
			}
			else if (tick == heldTicks + openTicks + secondHold) {
				vampire.check(state.isLocked(), "the second breath began anew: " + state.course() + " " + state.openness());
				vampire.succeed();
			}
		});
	}
}
