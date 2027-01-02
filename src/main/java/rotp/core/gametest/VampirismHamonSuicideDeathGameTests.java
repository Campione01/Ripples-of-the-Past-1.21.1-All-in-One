package rotp.core.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;

/**
 * How a vampire's held Hamon breath ends: burnt to nothing on the way, saved by a totem, or in Creative. A batch each: the
 * wave reaches the vampires of the tests beside it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VampirismHamonSuicideDeathGameTests {
	private static final int HOLD_TICKS = SunburstBody.VAMPIRE.breathTicks();

	private VampirismHamonSuicideDeathGameTests() {}

	@GameTest(template = "empty", batch = "vampire_hamon_suicide_death", timeoutTicks = 120)
	public static void burntToNothingBurstsBeforeTheBreathIsFull(GameTestHelper helper) {
		SunburstTestVampire vampire = new SunburstTestVampire(helper);
		int[] ticks = { 0 };
		vampire.onStart(vampire::press);
		vampire.onEachTick(() -> {
			int tick = ++ticks[0];
			SunburstState state = SunburstState.get(vampire.user);
			if (tick == 5) {
				// the burn of this tick has stopped his healing; the next one, in tick 10, takes 5 percent
				vampire.user.setHealth(vampire.user.getMaxHealth() * 0.04F);
			}
			else if (tick == 9) {
				vampire.check(state.course() == Course.OPENING && vampire.user.isAlive(), "burst too early: " + state.course());
			}
			else if (tick >= 10 && tick < 10 + SunburstState.LOCKED_TICKS) {
				vampire.check(state.isLocked() && vampire.user.isAlive() && !vampire.isActing(),
						"tick " + tick + ": " + state.course() + ", alive " + vampire.user.isAlive() + ", acting " + vampire.isActing());
			}
			else if (tick == 10 + SunburstState.LOCKED_TICKS) {
				vampire.check(vampire.death != null && vampire.death.is(ModDamageTypes.HAMON_SUNBURST) && !vampire.user.isAlive()
						&& state.course() == Course.GONE, "not dead of it: " + vampire.death + " " + state.course());
				// what every client does with the damage and the death it is told of
				vampire.user.handleDamageEvent(vampire.death);
				vampire.user.handleEntityEvent(EntityEvent.DEATH);
				vampire.check(vampire.cries == 0, "a body that has burst cried out " + vampire.cries + " time(s)");
				vampire.succeed();
			}
		});
	}

	@GameTest(template = "empty", batch = "vampire_hamon_suicide_totem", timeoutTicks = 160)
	public static void aTotemLeavesTheBodyWhole(GameTestHelper helper) {
		SunburstTestVampire vampire = new SunburstTestVampire(helper);
		vampire.onStart(() -> {
			vampire.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
			vampire.press();
		});
		wholeAgainAfterTheBurst(vampire, () -> {
			vampire.check(vampire.user.getOffhandItem().isEmpty(), "the totem was not used");
			vampire.user.invulnerableTime = 0;
			vampire.user.hurt(vampire.user.damageSources().generic(), 1000.0F);
			vampire.check(!vampire.user.isAlive() && vampire.cries == 1,
					"a whole body dying of a blow cried out " + vampire.cries + " time(s)");
		});
	}

	@GameTest(template = "empty", batch = "vampire_hamon_suicide_creative", timeoutTicks = 160)
	public static void inCreativeTheBodyIsWholeAgain(GameTestHelper helper) {
		SunburstTestVampire vampire = new SunburstTestVampire(helper, GameType.CREATIVE);
		vampire.onStart(vampire::press);
		wholeAgainAfterTheBurst(vampire, () -> vampire.check(vampire.user.getHealth() == vampire.user.getMaxHealth(),
				"Creative was burnt to " + vampire.user.getHealth()));
	}

	private static void wholeAgainAfterTheBurst(SunburstTestVampire vampire, Runnable alsoTrue) {
		int[] ticks = { 0 };
		vampire.onEachTick(() -> {
			int tick = ++ticks[0];
			SunburstState state = SunburstState.get(vampire.user);
			if (tick == HOLD_TICKS + SunburstState.LOCKED_TICKS - 1) {
				vampire.check(state.isLocked(), "did not burst: " + state.course());
			}
			else if (tick == HOLD_TICKS + SunburstState.LOCKED_TICKS) {
				vampire.check(vampire.user.isAlive() && state.course() == Course.WHOLE && state.openness() == 0.0F
						&& !ModStatusEffects.isStunned(vampire.user),
						"alive " + vampire.user.isAlive() + ", " + state.course() + " " + state.openness());
				alsoTrue.run();
				vampire.succeed();
			}
		});
	}
}
