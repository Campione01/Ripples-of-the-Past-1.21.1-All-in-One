package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.timestop.TimeStopLearning;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The owner, 2026-11-26: what breaks a time stop's charge. The World's breaks on one hit of a tenth of its user's max
 * health or on a push his knockback resistance does not cancel; Star Platinum's only on a push of at least
 * timeStopWindupPush; neither on being hit as such. A stun of the user or of his Stand breaks both ("眩暈都會打斷").
 * Inside the wind-up (the minimum release) a break leaves
 * nothing; after it the stop starts as if let go; between a double press's two presses it leaves the second press no
 * emergency stop. Every stop start is cancelled and counted here, so no test cell is ever frozen.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopWindupBreakGameTests {
	private static final short KEY = 31;
	private static final float MAX_HEALTH = 20.0F;
	// a setting a float push reaches exactly, so a push of it is the boundary and not a rounding above it
	private static final double EXACT_PUSH = 0.5D;

	private TimeStopWindupBreakGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aReplacementTimeStopBreaksNativeHoldAndEmergencyPress(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwReplacement", true)) {
			var abilities = c.power.getMoveset().abilities;
			Ability original = abilities.get("time_stop");
			var replacement = new TimeStopAbility(original.abilityType, original.getAbilityId());
			replacement.setIgnoresPerformerStun();
			abilities.put("time_stop", replacement);
			try {
				c.nativePress(1);
				c.assertCharging("the first C2S hold");
				int fullCharge = Math.round(c.charge().getCurPhaseLength());
				c.tick();
				c.stunUser();
				c.assertBroken("stunning the user while C2S still holds the key");
				c.cureStun();
				for (int tick = 0; tick <= fullCharge; tick++) {
					c.tick();
				}
				c.nativeRelease(1);
				helper.assertTrue(c.starts == 0 && c.charge() == null, "The old key fired after the stun wore off");

				c.nativePress(2);
				c.assertCharging("the first press before knockback");
				c.nativeRelease(2);
				helper.assertTrue(c.starts == 0, "The broken hold primed an emergency stop");
				c.push(threshold());
				c.nativePress(3);
				c.assertCharging("the next press after knockback");
				helper.assertTrue(c.starts == 0, "Knockback left the earlier press eligible for an emergency stop");

				int afterWindup = c.windup() + 1;
				for (int tick = 0; tick < afterWindup; tick++) {
					c.tick();
				}
				int releasedTicks = TimeStopLearning.getReleasedTimeStopTicks(
						TimeStopLearning.getSavedTimeStopTicks(c.power, replacement.getLearningAbilityName()),
						(int) c.charge().getPhaseTick(), c.charge().getCurPhaseLength());
				c.stunStand();
				helper.assertTrue(c.starts == 1 && c.lastStartTicks == releasedTicks && c.charge() == null,
						"Interrupting after the wind-up did not release the measured fraction");
				c.nativeRelease(3);
				c.nativePress(4);
				helper.assertTrue(c.starts == 1 && c.charge() == null, "A stunned Stand accepted a second press");
				c.nativeRelease(4);
			}
			finally {
				abilities.put("time_stop", original);
			}
		}
		helper.succeed();
	}

	// ---------------------------------------------------------------- The World

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aTenthOfTheWorldsUsersHealthInOneHitBreaksItsWindup(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwTenth")) {
			c.chargeInto(2);
			c.hurt(MAX_HEALTH * 0.1F);
			c.assertBroken("a hit of exactly a tenth of max health");
			c.release();
			helper.assertTrue(c.starts == 0, "The World's charge broken in its wind-up still stopped time at the release");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void justUnderATenthOfHealthLeavesTheWorldsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwUnderTenth")) {
			c.chargeInto(2);
			c.hurt(MAX_HEALTH * 0.099F);
			c.assertCharging("a hit of 9.9% of max health");
			c.releaseAfterWindup();
			helper.assertTrue(c.starts == 1, "The World's charge did not stop time after a 9.9% hit: starts " + c.starts);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aPushTheWorldsUserIsMovedByBreaksItsWindup(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwPushed")) {
			c.chargeInto(2);
			c.resistance(0.5D);
			c.push(0.02D);
			c.assertBroken("a push of 0.01 left by a knockback resistance of 0.5");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aPushTheWorldsUsersResistanceCancelsLeavesItsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwResisted")) {
			c.chargeInto(2);
			c.resistance(1.0D);
			c.push(3.0D);
			c.assertCharging("a push his full knockback resistance cancels");
			c.releaseAfterWindup();
			helper.assertTrue(c.starts == 1, "The World's charge did not stop time after a cancelled push");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void beingHitAsSuchLeavesTheWorldsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwPlainHit")) {
			c.chargeInto(2);
			c.hit(1.0F, 0.0F);
			c.assertCharging("a plain hit (its own 0.4 knockback, 5% of health)");
			c.releaseAfterWindup();
			helper.assertTrue(c.starts == 1, "The World's charge did not stop time after a plain hit");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunInTheWorldsWindupLeavesNothing(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunEarly")) {
			c.chargeInto(2);
			c.stunUser();
			c.assertBroken("a stun in the wind-up");
			c.release();
			helper.assertTrue(c.starts == 0, "The World's charge stunned in its wind-up still stopped time at the release");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunAfterTheWorldsWindupStopsTimeAtOnce(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunLate")) {
			c.chargePastWindup();
			c.stunUser();
			helper.assertTrue(c.starts == 1 && c.charge() == null,
					"A stun past The World's wind-up did not stop time at once: starts " + c.starts + ", charge " + c.charge());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunnedTheWorldsUserCannotBeginItsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunnedPress")) {
			c.stunUser();
			helper.assertTrue(!c.tryPress() && c.charge() == null, "A stunned user began The World's charge: " + c.charge());
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunBetweenTheTwoPressesLeavesTheWorldsNoEmergencyStop(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunDouble")) {
			c.press();
			c.release();
			c.stunUser();
			// worn off before the second press, which is let through and finds no first press left
			c.cureStun();
			c.press();
			helper.assertTrue(c.starts == 0, "The World's second press stopped time after a stun between the two presses");
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunOfTheStandAloneBreaksTheWorldsChargeAsTheUsersDoes(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunStand")) {
			c.chargeInto(2);
			c.stunStand();
			c.assertBroken("a stun of the Stand alone in the wind-up");
		}
		try (Charger c = new Charger(helper, "the_world", "TheWorldsStunStandLate")) {
			c.chargePastWindup();
			c.stunStand();
			helper.assertTrue(c.starts == 1 && c.charge() == null, "A stun of the Stand alone past The World's wind-up did not"
					+ " stop time at once: starts " + c.starts + ", charge " + c.charge());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aBreakAfterTheWorldsWindupStopsTimeAtOnce(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwLateBreak")) {
			c.chargePastWindup();
			c.hurt(MAX_HEALTH * 0.1F);
			helper.assertTrue(c.starts == 1 && c.charge() == null,
					"A break past The World's wind-up did not stop time at once: starts " + c.starts + ", charge " + c.charge());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aBreakBetweenTheTwoPressesLeavesTheWorldNoEmergencyStop(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwDoubleBroken")) {
			c.press();
			c.release();
			c.hurt(MAX_HEALTH * 0.1F);
			c.press();
			helper.assertTrue(c.starts == 0, "The second press stopped time after a break between the two presses");
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aBreakWhileTheFirstPressIsHeldLeavesTheWorldNoEmergencyStop(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwDoubleHeld")) {
			c.chargeInto(1);
			c.hurt(MAX_HEALTH * 0.1F);
			c.release();
			// the broken charge leaves its slot at the next tick, as a real second press never comes in the same one
			c.tick();
			c.press();
			helper.assertTrue(c.starts == 0, "The second press stopped time after the first press's charge was broken");
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void anUnbrokenDoublePressStillStopsTheWorldsTimeAtOnce(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "the_world", "TwDoubleClean")) {
			c.press();
			c.release();
			c.hurt(MAX_HEALTH * 0.05F);
			c.press();
			helper.assertTrue(c.starts == 1, "A double press with only a small hit between did not stop time at once");
			c.release();
		}
		helper.succeed();
	}

	// ---------------------------------------------------------------- Star Platinum

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aPushOfTheSettingBreaksStarPlatinumsWindup(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpAtThreshold")) {
			c.chargeInto(2);
			c.push(threshold());
			c.assertBroken("a push of exactly timeStopWindupPush");
			c.release();
			helper.assertTrue(c.starts == 0, "Star Platinum's charge broken in its wind-up still stopped time");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aPushJustUnderTheSettingLeavesStarPlatinumsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpUnderThreshold")) {
			c.chargeInto(2);
			c.push(threshold() - 0.01D);
			c.assertCharging("a push just under timeStopWindupPush");
			c.releaseAfterWindup();
			helper.assertTrue(c.starts == 1, "Star Platinum's charge did not stop time after a push under the setting");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void starPlatinumsResistanceDecidesWhetherAPushBreaks(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpResisted")) {
			c.chargeInto(2);
			c.resistance(0.5D);
			c.push(threshold() * 2.0D - 0.02D);
			c.assertCharging("a push resistance brings under the setting");
			c.push(threshold() * 2.0D);
			c.assertBroken("a push resistance brings to the setting");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void heavyDamageLeavesStarPlatinumsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpDamage")) {
			c.chargeInto(2);
			c.hurt(MAX_HEALTH * 0.3F);
			c.assertCharging("a hit of 30% of max health");
			c.releaseAfterWindup();
			helper.assertTrue(c.starts == 1, "Star Platinum's charge did not stop time after heavy damage");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void onlyWhatAHitAddsToItsKnockbackCountsForStarPlatinum(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpHitAdds")) {
			c.chargeInto(2);
			c.hit(1.0F, (float) threshold() - 0.05F);
			c.assertCharging("a hit that adds less than the setting to its 0.4");
			c.hit(1.0F, (float) threshold());
			c.assertBroken("a hit that adds the setting to its 0.4");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aBlastPushOfTheSettingBreaksStarPlatinumsWindupAndALesserOneDoesNot(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpBlast")) {
			c.chargeInto(2);
			c.blast(threshold() - 0.01D);
			c.assertCharging("a blast push just under timeStopWindupPush");
			c.blast(threshold());
			c.assertBroken("a blast push of timeStopWindupPush");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunInStarPlatinumsWindupLeavesNothing(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "StarPlatinumsStunEarly")) {
			c.chargeInto(2);
			c.stunUser();
			c.assertBroken("a stun in the wind-up");
			c.release();
			helper.assertTrue(c.starts == 0, "Star Platinum's charge stunned in its wind-up still stopped time at the release");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunAfterStarPlatinumsWindupStopsTimeAtOnce(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "StarPlatinumsStunLate")) {
			c.chargePastWindup();
			c.stunUser();
			helper.assertTrue(c.starts == 1 && c.charge() == null,
					"A stun past Star Platinum's wind-up did not stop time at once: starts " + c.starts + ", charge " + c.charge());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunnedStarPlatinumsUserCannotBeginItsCharge(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "StarPlatinumsStunnedPress")) {
			c.stunUser();
			helper.assertTrue(!c.tryPress() && c.charge() == null, "A stunned user began Star Platinum's charge: " + c.charge());
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aStunBetweenTheTwoPressesLeavesStarPlatinumsNoEmergencyStop(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "StarPlatinumsStunDouble")) {
			c.press();
			c.release();
			c.stunUser();
			// worn off before the second press, which is let through and finds no first press left
			c.cureStun();
			c.press();
			helper.assertTrue(c.starts == 0, "Star Platinum's second press stopped time after a stun between the two presses");
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aPushBetweenTheTwoPressesLeavesStarPlatinumNoEmergencyStop(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpDoubleBroken")) {
			c.press();
			c.release();
			c.push(threshold());
			c.press();
			helper.assertTrue(c.starts == 0, "Star Platinum's second press stopped time after a push between the presses");
			c.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = GameTestBatches.TIME_STOP)
	public static void aSmallPushBetweenTheTwoPressesStillLetsStarPlatinumStopTime(GameTestHelper helper) {
		try (Charger c = new Charger(helper, "star_platinum", "SpDoubleClean")) {
			c.press();
			c.release();
			c.push(threshold() - 0.01D);
			c.press();
			helper.assertTrue(c.starts == 1, "Star Platinum's double press did not stop time after a push under the setting");
			c.release();
		}
		helper.succeed();
	}

	private static double threshold() {
		return JojoModConfig.getCommonConfigInstance(false).timeStopWindupPush.get();
	}

	@SuppressWarnings("unchecked")
	private static ModConfigSpec.ConfigValue<Double> pushSetting() {
		return (ModConfigSpec.ConfigValue<Double>) JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Stand settings", "Time Stop", "timeStopWindupPush"));
	}

	/** A player with this Stand at Resolve 4, out, its time stop unlocked; every stop it would start is cancelled and counted. */
	private static final class Charger implements AutoCloseable {
		private final GameTestHelper helper;
		private final Player user;
		private final StandPower power;
		private final StandType type;
		private final StandEntity stand;
		private final Consumer<TimeStopLifecycleEvent.PreStart> counter;
		// each test runs in one call, so no other test sees the setting it is given
		private final double pushBefore = pushSetting().get();
		private int starts;
		private int lastStartTicks;

		private Charger(GameTestHelper helper, String standId, String name) {
			this(helper, standId, name, false);
		}

		private Charger(GameTestHelper helper, String standId, String name, boolean networked) {
			this.helper = helper;
			user = networked ? new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name))
					: GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 pos = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
			user.setNoGravity(true);
			user.moveTo(pos.x, pos.y, pos.z, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the user " + name);
			counter = event -> {
				if (event.getInstance().userId() == user.getId()) {
					starts++;
					lastStartTicks = event.getInstance().ticksLeft();
					event.setCanceled(true);
				}
			};
			NeoForge.EVENT_BUS.addListener(TimeStopLifecycleEvent.PreStart.class, counter);
			pushSetting().set(EXACT_PUSH);
			try {
				type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standId));
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Could not grant " + standId);
				power.setResolveLevel(4);
				power.getCurTypeData()._lockedAbilities.remove("time_stop");
				power.setStamina(power.getMaxStamina());
				helper.assertTrue(type.summon(user, power), "Could not summon " + standId);
				stand = power.getSummonedStandEntity();
				helper.assertTrue(stand != null && power.getAbility("time_stop").isAbilityUnlocked(power),
						"setup: " + standId + " is not out or its time stop is locked");
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
				user.setHealth(MAX_HEALTH);
			}
			catch (RuntimeException | Error setupFailure) {
				pushSetting().set(pushBefore);
				NeoForge.EVENT_BUS.unregister(counter);
				GameTestPlayers.discardAfterFailedSetup(user);
				throw setupFailure;
			}
		}

		void press() {
			helper.assertTrue(tryPress(), "setup: the time stop press was refused");
		}

		boolean tryPress() {
			power.setStamina(power.getMaxStamina());
			BufferingState state = BufferingState.clickCanBuffer();
			Ability base = power.getAbility("time_stop");
			AbilityConditionCheck container = resolve(power, base);
			if (container != null && AbilityInput.withConditionCheck(container, user, InputMethod.HOLD)) {
				AbilityInput.keyPress(KEY, container.ability, user, null, InputMethod.HOLD, 0, state, base.getAbilityId());
			}
			return state.isActionSuccess;
		}

		void release() {
			AbilityInput.keyRelease(KEY, user);
		}

		void nativePress(long generation) {
			Ability ability = power.getAbility("time_stop");
			resolve(power, ability);
			receive(ClAbilityInputPacket.keyPress(KEY, generation, user, ability, InputEventType.PRESS_HOLD, 0));
		}

		void nativeRelease(long generation) {
			receive(ClAbilityInputPacket.releaseHold(KEY, generation));
		}

		private void receive(ClAbilityInputPacket packet) {
			IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return (ServerPlayer) user;
						}
						throw new UnsupportedOperationException(method.getName());
					});
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
			try {
				Field type = ClAbilityInputPacket.class.getDeclaredField("type");
				type.setAccessible(true);
				Object previous = type.get(null);
				try {
					ClAbilityInputPacket.Handler handler = new ClAbilityInputPacket.Handler(packet.type().id());
					handler.encode(packet, buffer);
					handler.handle(handler.decode(buffer), context);
				}
				finally {
					type.set(null, previous);
				}
			}
			catch (ReflectiveOperationException failure) {
				throw new AssertionError("Could not restore the registered ability input handler", failure);
			}
			finally {
				buffer.release();
			}
		}

		@javax.annotation.Nullable
		EntityActionInstance charge() {
			EntityActionInstance action = LivingComponentAction.getCurEntityAction(user, PowerClass.STAND);
			return action != null && !action.isOver() && action.getPhase() == ActionPhase.BUTTON_CHARGE ? action : null;
		}

		int windup() {
			EntityActionInstance charge = charge();
			helper.assertTrue(charge != null, "setup: no charge to measure");
			return TimeStopAbility.getMinReleaseChargeTicks(charge.getCurPhaseLength());
		}

		// presses the key and ticks the charge this far into it
		void chargeInto(int ticks) {
			press();
			helper.assertTrue(charge() != null, "setup: the press started no charge");
			for (int tick = 0; tick < ticks; tick++) {
				tick();
			}
			helper.assertTrue(charge() != null && charge().getPhaseTick() >= ticks,
					"setup: the charge is not " + ticks + " ticks in: " + charge());
		}

		void chargePastWindup() {
			press();
			int past = windup() + 1;
			for (int tick = 0; tick < past; tick++) {
				tick();
			}
			helper.assertTrue(charge() != null, "setup: the charge ended before its wind-up was past");
		}

		void releaseAfterWindup() {
			EntityActionInstance charge = charge();
			helper.assertTrue(charge != null, "setup: no charge to let go");
			int windup = windup();
			while (charge() != null && charge().getPhaseTick() < windup) {
				tick();
			}
			release();
		}

		void tick() {
			LivingComponentAction.getComponent(user, PowerClass.STAND).tick();
			LivingComponentAction.getComponent(stand).tick();
		}

		void hurt(float amount) {
			float before = user.getHealth();
			user.invulnerableTime = 0;
			user.hurt(user.damageSources().generic(), amount);
			helper.assertTrue(Math.abs(before - user.getHealth() - amount) < 1.0E-4F,
					"setup: the hit took " + (before - user.getHealth()) + " health, not " + amount);
			user.setHealth(MAX_HEALTH);
		}

		// a pig's hit, its knockback raised by this much as a Stand's punch raises it
		void hit(float amount, float addedKnockback) {
			Pig pig = EntityType.PIG.create(helper.getLevel());
			helper.assertTrue(pig != null, "setup: no pig");
			pig.moveTo(user.getX() + 1.0D, user.getY(), user.getZ());
			DamageSource source = user.damageSources().mobAttack(pig);
			if (addedKnockback != 0) {
				((DamageSourceModified) source).jojo_ripples$modifyKnockback(addedKnockback, 1);
			}
			user.invulnerableTime = 0;
			user.hurt(source, amount);
			user.setHealth(MAX_HEALTH);
			user.setDeltaMovement(Vec3.ZERO);
		}

		void push(double strength) {
			user.knockback(strength, 1.0D, 0.0D);
			user.setDeltaMovement(Vec3.ZERO);
		}

		void resistance(double value) {
			user.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(value);
		}

		// the push an explosion beside the user hands to its listeners (Explosion.explode), as long as this, posted as the
		// game posts it; what vanilla makes of a blast's distance and cover is vanilla's. A real blast would not move this
		// user: vanilla pushes a player on his own client (the vector rides in the explode packet), and a mock player has
		// no client, so posting the event is how a test reaches the rule.
		void blast(double push) {
			Explosion explosion = new Explosion(helper.getLevel(), null, user.getX() + 1.0D, user.getY(), user.getZ(), 1.0F,
					false, Explosion.BlockInteraction.KEEP);
			NeoForge.EVENT_BUS.post(new ExplosionKnockbackEvent(helper.getLevel(), explosion, user, new Vec3(-push, 0.0D, 0.0D)));
		}

		// the user's stun passes on to his summoned Stand at once (ModStatusEffects.SHARED_EFFECTS_FROM_USER)
		void stunUser() {
			user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
			helper.assertTrue(ModStatusEffects.isStunned(user) && ModStatusEffects.isStunned(stand), "setup: the stun did not take");
		}

		void stunStand() {
			stand.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
			helper.assertTrue(!ModStatusEffects.isStunned(user) && ModStatusEffects.isStunned(stand),
					"setup: the Stand's stun did not take, or took the user too");
		}

		void cureStun() {
			user.removeEffect(ModStatusEffects.STUN);
			stand.removeEffect(ModStatusEffects.STUN);
		}

		void assertBroken(String what) {
			helper.assertTrue(charge() == null && starts == 0, type.getId().getPath() + "'s charge was not broken by " + what
					+ ": charge " + charge() + ", starts " + starts);
		}

		void assertCharging(String what) {
			helper.assertTrue(charge() != null, type.getId().getPath() + "'s charge was broken by " + what);
		}

		@Override
		public void close() {
			pushSetting().set(pushBefore);
			NeoForge.EVENT_BUS.unregister(counter);
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
			LivingComponentAction.getComponent(user, PowerClass.STAND).setAction(null, SyncType.NO_SYNC);
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}

	// the power resolves its keys once a tick (Power.updateAvailableMoves)
	private static AbilityConditionCheck resolve(Power<?> power, Ability ability) {
		try {
			Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
			cached.setAccessible(true);
			cached.setBoolean(power, false);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
		}
		return power.updateAvailableMoves().getContextVariationContainer(ability);
	}
}
