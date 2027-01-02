package rotp.core.gametest;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.subsystems.target.ActionTarget;

/**
 * Somebody who holds Hamon and an undead body or a Pillar Man's, and uses it: every key goes through the client's own packet,
 * every tick is the world's.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UndeadHamonUserGameTests {
	/** The powers' attributes settle before anything is measured. */
	private static final int SETTLING_TICKS = 5;
	private static final int BREATH_BURN_PERIOD_TICKS = 5;

	private UndeadHamonUserGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aZombieWhoBreathesHamonBursts(GameTestHelper helper) {
		breathesUntilItBursts(new User(helper, 470, ModPlayerPowers.ZOMBIE.get()), SunburstBody.ZOMBIE);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aVampireWhoBreathesHamonBursts(GameTestHelper helper) {
		breathesUntilItBursts(new User(helper, 471, ModPlayerPowers.VAMPIRISM.get()), SunburstBody.VAMPIRE);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aPillarManWhoBreathesHamonBursts(GameTestHelper helper) {
		breathesUntilItBursts(new User(helper, 472, ModPlayerPowers.PILLAR_MAN.get()), SunburstBody.PILLAR_MAN);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aZombiesHamonMovesBurnIt(GameTestHelper helper) {
		movesBurnTheirShares(new User(helper, 473, ModPlayerPowers.ZOMBIE.get()), SunburstBody.ZOMBIE);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aVampiresHamonMovesBurnIt(GameTestHelper helper) {
		movesBurnTheirShares(new User(helper, 474, ModPlayerPowers.VAMPIRISM.get()), SunburstBody.VAMPIRE);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aPillarMansHamonMovesBurnIt(GameTestHelper helper) {
		movesBurnTheirShares(new User(helper, 475, ModPlayerPowers.PILLAR_MAN.get()), SunburstBody.PILLAR_MAN);
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aHumanUsesHamonUnharmed(GameTestHelper helper) {
		User human = new User(helper, 476, null);
		helper.startSequence().thenIdle(SETTLING_TICKS)
				.thenExecute(() -> human.press("hamon_breath", InputEventType.PRESS_HOLD))
				.thenIdle(SunburstBody.PILLAR_MAN.breathTicks() + 5)
				.thenExecute(() -> {
					helper.assertTrue(human.lost() == 0.0F && human.state().course() == Course.WHOLE
							&& !SunburstState.isBurntOpen(human.player), "breathing Hamon burnt a human");
					human.release();
				})
				.thenIdle(5)
				.thenExecute(() -> human.click("hamon_overdrive"))
				.thenIdle(15)
				.thenExecute(() -> {
					helper.assertTrue(human.struck.getHealth() < human.struck.getMaxHealth(), "the human's Overdrive did not land");
					helper.assertTrue(human.lost() == 0.0F && human.state().course() == Course.WHOLE, "Hamon burnt a human");
				}).thenSucceed();
	}

	private static void breathesUntilItBursts(User user, SunburstBody body) {
		int[] ticks = { -SETTLING_TICKS };	// since the press
		user.helper.onEachTick(() -> {
			int tick = ++ticks[0];
			SunburstState state = user.state();
			if (tick == 0) {
				user.whole();
				user.press("hamon_breath", InputEventType.PRESS_HOLD);
			}
			else if (tick == body.breathTicks() - 1) {
				int paidTicks = tick / BREATH_BURN_PERIOD_TICKS * BREATH_BURN_PERIOD_TICKS;
				user.check(state.course() == Course.OPENING && SunburstState.isBurntOpen(user.player), "a tick before the burst: " + state.course() + " " + state.openness());
				user.near(user.lost(), body.breathLoss(paidTicks / (float) body.breathTicks()), "burnt by breathing");
			}
			else if (tick >= body.breathTicks() && tick < body.breathTicks() + SunburstState.LOCKED_TICKS) {
				user.check(state.isLocked() && user.player.isAlive(), "tick " + tick + " of the breath: " + state.course()
						+ ", openness " + state.openness() + ", alive " + user.player.isAlive());
			}
			else if (tick == body.breathTicks() + SunburstState.LOCKED_TICKS) {
				user.assertDeadOfIt();
				user.helper.succeed();
			}
		});
	}

	private static void movesBurnTheirShares(User user, SunburstBody body) {
		GameTestHelper helper = user.helper;
		helper.startSequence().thenIdle(SETTLING_TICKS)
				.thenExecute(() -> user.click("hamon_overdrive"))
				.thenIdle(15)
				.thenExecute(() -> {
					helper.assertTrue(user.struck.getHealth() < user.struck.getMaxHealth(), "the Overdrive did not land");
					user.near(user.lost(), body.moveLoss(Weight.LIGHT), "Overdrive");
					user.click("hamon_beat");
				})
				.thenIdle(15)
				.thenExecute(() -> {
					user.near(user.lost(), body.moveLoss(Weight.HEAVY), "Overdrive Beat");
					user.whole();
					user.press("overdrive_barrage", InputEventType.PRESS_HOLD);
				})
				.thenIdle(SunburstState.BEAT_TICKS + 5)
				.thenExecute(() -> {
					user.release();
					user.near(user.lost(), body.moveLoss(Weight.LIGHT), "two beats of the Overdrive Barrage");
				})
				.thenIdle(15)
				.thenExecute(() -> {
					user.click("hamon_overdrive");
					user.player.setHealth(user.player.getMaxHealth() * body.moveLoss(Weight.LIGHT) * 0.5F);
				})
				.thenWaitUntil(() -> helper.assertTrue(user.state().isLocked(), "burnt to nothing, but " + user.state().course()))
				.thenIdle(SunburstState.LOCKED_TICKS)
				.thenExecute(user::assertDeadOfIt)
				.thenSucceed();
	}

	private static final class User {
		private static final short KEY = 72;

		final GameTestHelper helper;
		final CreatureScene.TestPlayer player;
		/** Stands before the user and does not die of anything here. */
		final LivingEntity struck;
		private final PlayerPower hamonPower;
		private final HamonData hamon;
		private long inputGeneration;

		/** @param body what is held beside Hamon, null for a human */
		User(GameTestHelper helper, int lane, @Nullable PlayerPowerType<?> body) {
			this.helper = helper;
			CreatureScene ground = CreatureScene.open(helper, lane);
			player = ground.player("Undead", ground.at(0, 0));
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
			hamon.raiseToFull(player);
			hamon.learnSkill(ModHamonSkills.OVERDRIVE_BARRAGE.get());
			if (body != null) {
				power.setPowerType(body);
			}
			hamonPower = power.heldPower(ModPlayerPowers.HAMON.get());
			helper.assertTrue(hamonPower != null, "Hamon was lost to " + body);
			EntityWeaknesses.setSuppression(player, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL);
			Cow cow = ground.mob(EntityType.COW, ground.at(0, 2), false);
			cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0D);
			cow.setHealth(cow.getMaxHealth());
			struck = cow;
			ground.onClose(this::release);
		}

		SunburstState state() {
			return SunburstState.get(player);
		}

		/** Full health and a full bar. */
		void whole() {
			player.setHealth(player.getMaxHealth());
			hamon.setEnergy(hamon.getMaxEnergy());
		}

		/** The share of the maximum health that is gone. */
		float lost() {
			return 1.0F - player.getHealth() / player.getMaxHealth();
		}

		/** One click of a whole user. */
		void click(String move) {
			whole();
			press(move, InputEventType.PRESS_CLICK);
			release();
		}

		void press(String move, InputEventType type) {
			Ability ability = hamonPower.getAbility(move);
			helper.assertTrue(ability != null, "Hamon has no move " + move);
			PuppetScene.send(player, ClAbilityInputPacket.keyPress(KEY, ++inputGeneration, player, ability, ability, type, 0.0F,
					new ActionTarget(struck), ActionTarget.EMPTY), ClAbilityInputPacket.Handler::new);
			EntityActionInstance action = LivingComponentAction.getCurEntityAction(player);
			check(action != null && action.ability == ability, move + " did not begin: " + player.actionBar);
		}

		void release() {
			PuppetScene.send(player, ClAbilityInputPacket.releaseHold(KEY, inputGeneration), ClAbilityInputPacket.Handler::new);
		}

		void assertDeadOfIt() {
			check(!player.isAlive() && state().course() == Course.GONE && player.getLastDamageSource() != null
					&& player.getLastDamageSource().is(ModDamageTypes.HAMON_SUNBURST),
					"not dead of it: alive " + player.isAlive() + ", " + state().course() + ", " + player.getLastDamageSource());
		}

		void check(boolean valid, String message) {
			helper.assertTrue(valid, "UNDEAD-USER: " + message);
		}

		void near(float actual, float expected, String what) {
			check(Math.abs(actual - expected) < 0.002F, what + ": expected a loss of " + expected + ", got " + actual);
		}
	}
}
