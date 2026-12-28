package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.MeleeReachProfile.Group;
import rotp.core.api.stand.StandMeleeReachQuery;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.impl.stands.starplatinum.SPStarFingerEntity;
import rotp.core.impl.stands.starplatinum.StarFingerAbility.StarFingerInstance;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/*
 * The owner's melee groups and the two server settings (2026-12-17, StandMeleeReach), with Stand bodies made in the test:
 * the control type decides who is melee whatever its range, the core's rows name group 2 (with their full-strength range F
 * and farthest reach M), group 3 and the Stands that are not melee. A Stand whose F is short of its user's five blocks keeps
 * 85% up to them. The strict melee distance: full within F, 50 points less a block, a tenth at least, nothing past F + 2.
 * The melee reach limit: nothing melee past 8 blocks, remote movement included; Stands that are not melee and a skill with
 * its own range keep theirs. The settings are the server's, so each test that turns one on has its own batch.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandMeleeReachRulesGameTests {
	private static final String STRICT = "strictMeleeStandDistance";
	private static final String LIMIT = "limitMeleeStandReach";
	private static final double EPSILON = 1.0E-6D;

	private StandMeleeReachRulesGameTests() {}

	private enum Body {
		CLOSE_TWELVE("rotp_test:close_twelve", StandControlType.CLOSE_RANGE_DIRECT, 6, 12),
		HYBRID_FIFTY("rotp_test:hybrid_fifty", StandControlType.HYBRID_FORM, 25, 50),
		REMOTE("rotp_test:remote", StandControlType.LONG_DISTANCE_OPERATION, 20, 40),
		SHORT("rotp_test:short_reach", StandControlType.CLOSE_RANGE_DIRECT, 1, 2),
		TWOH("rotp_twoh:the_world_over_heaven", StandControlType.CLOSE_RANGE_DIRECT, 6, 12),
		GER("geraddon:ger_stand", StandControlType.CLOSE_RANGE_DIRECT, 7, 10.5),
		THE_FOOL("rotp_the_fool:the_fool", StandControlType.CLOSE_RANGE_DIRECT, 10, 20),
		PLANET_WAVES("rotp_pw:pw", StandControlType.CLOSE_RANGE_DIRECT, 17, 18),
		JUSTICE("rotp_justice:justice", StandControlType.HYBRID_FORM, 50, 100),
		TOWER_OF_GRAY("rotp_tog:tower_of_gray", StandControlType.HYBRID_FORM, 25, 50),
		GREEN_DAY("rotp_zgd:green_day", StandControlType.CLOSE_RANGE_DIRECT, 2, 128);

		final String id;
		final StandControlType control;
		final double effective;
		final double max;

		Body(String id, StandControlType control, double effective, double max) {
			this.id = id;
			this.control = control;
			this.effective = effective;
			this.max = max;
		}

		EntityStandType type() {
			MovesetBuilder moveset = new MovesetBuilder().addHumanoidStandStuff()
					.addAbility("punch", ModStandAbilities.PUNCH)
					.addSkill(StandUnlockableSkill.startingAbility("punch"));
			return new EntityStandType(new StandStats.Builder().power(10.0D).speed(10.0D).range(effective, max)
					.durability(12.0D).precision(8.0D).build(), moveset, ResourceLocation.parse(id), control, effective, max,
					true, control != StandControlType.LONG_DISTANCE_OPERATION);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_melee_reach_rule_groups")
	public static void meleeFollowsTheControlTypeAndTheCoreRowsWhateverTheRange(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		try (Scene s = new Scene(helper, Body.CLOSE_TWELVE)) {
			s.group(wrong, Group.CLOSE_RANGE);
			s.reach(wrong, 12, 12, 15, 18);
		}
		try (Scene s = new Scene(helper, Body.HYBRID_FIFTY)) {
			s.group(wrong, Group.CLOSE_RANGE);
			s.reach(wrong, 50, 50, 62.5, 75);
		}
		try (Scene s = new Scene(helper, Body.REMOTE)) {
			s.group(wrong, Group.NONE);
			s.movement(wrong, 20, 40);
		}
		try (Scene s = new Scene(helper, Body.TWOH)) {
			s.group(wrong, Group.ATTACK_DISTANCE);
			s.reach(wrong, 12, 12, 20, 20);
		}
		try (Scene s = new Scene(helper, Body.GER)) {
			s.group(wrong, Group.ATTACK_DISTANCE);
			s.reach(wrong, 10, 10, 15, 15);
		}
		try (Scene s = new Scene(helper, Body.THE_FOOL)) {
			s.group(wrong, Group.ATTACK_DISTANCE);
			s.reach(wrong, 20, 20, 25, 30);
		}
		try (Scene s = new Scene(helper, Body.PLANET_WAVES)) {
			s.group(wrong, Group.ATTACK_DISTANCE);
			s.reach(wrong, 18, 18, 22.5, 27);
		}
		try (Scene s = new Scene(helper, Body.JUSTICE)) {
			s.group(wrong, Group.NONE);
			s.movement(wrong, 50, 100);
		}
		try (Scene s = new Scene(helper, Body.TOWER_OF_GRAY)) {
			s.group(wrong, Group.NONE);
			s.movement(wrong, 25, 50);
		}
		try (Scene s = new Scene(helper, Body.GREEN_DAY)) {
			s.group(wrong, Group.HOLDER_REACH_ONLY);
			s.check(wrong, "base reach", StandMeleeReach.baseReach(s.stand, s.user), 5);
			s.check(wrong, "farthest reach", StandMeleeReach.maxReach(s.stand, s.user, false), 6.25);
			s.movement(wrong, 2, 128);
		}
		// a Stand whose full-strength range of 2 is short of its user's 5: 85% up to 5, then to a quarter at 7.5 (remote)
		try (Scene s = new Scene(helper, Body.SHORT)) {
			s.group(wrong, Group.CLOSE_RANGE);
			s.reach(wrong, 2, 5, 6.25, 7.5);
			s.strength(wrong, 1.5, 1.0F);
			s.strength(wrong, 3.0, 0.85F);
			s.strength(wrong, 5.0, 0.85F);
			s.strength(wrong, 6.25, 0.55F);
			s.strength(wrong, 8.0, 0.25F);
			s.stand.setManuallyControlled(true);
			s.placeAway(3.0);
			s.stand.updateStrengthMultipliers();
			s.check(wrong, "remote weakening at 3 blocks", s.stand.rangeEfficiency, 0.85F);
		}
		helper.assertTrue(wrong.isEmpty(), "Melee groups: " + String.join("; ", wrong));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_melee_reach_rule_strict")
	public static void strictMeleeDistanceKeepsFullStrengthWithinTheRangeAndNothingPastTwoBlocks(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		try (Setting strict = new Setting(STRICT, true)) {
			try (Scene s = new Scene(helper, Body.SHORT)) {
				s.reach(wrong, 2, 2, 4, 4);
				for (boolean remote : new boolean[] { false, true }) {
					s.strike(wrong, 1.5, remote, 1.0F);
					s.strike(wrong, 3.0, remote, 0.5F);
					s.strike(wrong, 3.5, remote, 0.25F);
					s.strike(wrong, 3.9, remote, 0.1F);
				}
				// the Stand's weakening for all else it does (its precision and speed too) keeps the margin's
				s.strength(wrong, 3.0, 0.85F);
				s.movement(wrong, 2, 4);
				s.leash(wrong, 6.0, 4);
			}
			try (Scene s = new Scene(helper, Body.CLOSE_TWELVE)) {
				s.reach(wrong, 12, 12, 14, 14);
				s.strike(wrong, 13.0, false, 0.5F);
			}
			// a farthest reach of its own reaches no further than F + 2 either
			try (Scene s = new Scene(helper, Body.TWOH)) {
				s.reach(wrong, 12, 12, 14, 14);
			}
			try (Scene s = new Scene(helper, Body.GER)) {
				s.reach(wrong, 10, 10, 12, 12);
			}
			try (Scene s = new Scene(helper, Body.GREEN_DAY)) {
				s.check(wrong, "group 3 base reach", StandMeleeReach.baseReach(s.stand, s.user), 5);
				s.check(wrong, "group 3 farthest reach", StandMeleeReach.maxReach(s.stand, s.user, false), 6.25);
			}
			try (Scene s = new Scene(helper, Body.JUSTICE)) {
				s.movement(wrong, 50, 100);
			}
		}
		try (Scene s = new Scene(helper, Body.TWOH)) {
			s.reach(wrong, 12, 12, 20, 20);
		}
		helper.assertTrue(wrong.isEmpty(), "Strict melee distance: " + String.join("; ", wrong));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_melee_reach_rule_limit")
	public static void meleeReachLimitHoldsMeleeToEightBlocksAndLeavesTheOthers(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		try (Setting limit = new Setting(LIMIT, true)) {
			try (Scene s = new Scene(helper, Body.THE_FOOL)) {
				s.reach(wrong, 8, 8, 8, 8);
				// cut short, not squeezed: full strength reaches as far as the limit
				s.strength(wrong, 7.5, 1.0F);
				s.movement(wrong, 8, 8);
				s.leash(wrong, 12.0, 8);
			}
			try (Scene s = new Scene(helper, Body.TWOH)) {
				s.reach(wrong, 8, 8, 8, 8);
			}
			try (Scene s = new Scene(helper, Body.CLOSE_TWELVE)) {
				s.reach(wrong, 8, 8, 8, 8);
			}
			try (Scene s = new Scene(helper, Body.SHORT)) {
				s.reach(wrong, 2, 5, 6.25, 7.5);
			}
			try (Scene s = new Scene(helper, Body.GREEN_DAY)) {
				s.check(wrong, "group 3 farthest reach", StandMeleeReach.maxReach(s.stand, s.user, false), 6.25);
			}
			try (Scene s = new Scene(helper, Body.JUSTICE)) {
				s.movement(wrong, 50, 100);
			}
			try (Scene s = new Scene(helper, Body.REMOTE)) {
				s.movement(wrong, 20, 40);
			}
			// both on: the stricter of the two holds
			try (Setting strict = new Setting(STRICT, true)) {
				try (Scene s = new Scene(helper, Body.THE_FOOL)) {
					s.reach(wrong, 8, 8, 8, 8);
				}
				try (Scene s = new Scene(helper, Body.SHORT)) {
					s.reach(wrong, 2, 2, 4, 4);
				}
				// a client moves the Stand it controls itself: both settings reach its copy
				RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
				try {
					new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
					JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
					JojoModConfig.Common client = JojoModConfig.getCommonConfigInstance(true);
					if (!client.limitMeleeStandReach.get() || !client.strictMeleeStandDistance.get()) {
						wrong.add("the settings did not reach the client copy: limit " + client.limitMeleeStandReach.get()
								+ ", strict " + client.strictMeleeStandDistance.get());
					}
				}
				finally {
					buf.release();
					JojoModConfig.resetSyncedConfig();
				}
			}
		}
		try (Scene s = new Scene(helper, Body.THE_FOOL)) {
			s.reach(wrong, 20, 20, 25, 30);
		}
		helper.assertTrue(wrong.isEmpty(), "Melee reach limit: " + String.join("; ", wrong));
		helper.succeed();
	}

	/*
	 * With either setting the farthest reach holds a punch wherever the Stand stands. Left 7.5 blocks out, or under remote
	 * control, a Stand reaches a cow past it from where it stands only with both settings off; under remote control the
	 * Stand itself stands within it too. There a strike is as strong as the farther of the Stand and its cow allows, once:
	 * with the Stand's own weakening, which the strict distance leaves alone (cows at the user's eye height, so a cow at z
	 * is z - 0.45 from the eyes).
	 */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_melee_reach_rule_strike_limit")
	public static void meleeSettingsHoldAPunchFromWhereverTheStandStands(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		// farthest reach 15, 8 with the limit
		try (Scene s = new Scene(helper, Body.CLOSE_TWELVE)) {
			s.punching();
			s.stand.setCanFollowUser(false);
			s.placeAway(7.5);
			Cow past = s.cow(9.6);
			Cow within = s.cow(8.2);
			s.strikes(wrong, past, true, "left, both settings off");
			try (Setting limit = new Setting(LIMIT, true)) {
				s.strikes(wrong, past, false, "left, the limit on");
				s.strikes(wrong, within, true, "left, within the limit");
			}
		}
		// full strength 2, 85% to the user's 5, remote farthest reach 7.5 (within the limit), 4 when strict
		try (Scene s = new Scene(helper, Body.SHORT)) {
			s.punching();
			s.stand.setManuallyControlled(true);
			s.placeAway(7.0);
			Cow past = s.cow(8.6);
			Cow behind = s.cow(7.6);
			Cow far = s.cow(6.0);
			Cow near = s.cow(2.0);
			s.strikes(wrong, past, true, "remote, both settings off");
			try (Setting limit = new Setting(LIMIT, true)) {
				s.strikes(wrong, past, false, "remote, the cow past the farthest reach");
				s.strikes(wrong, behind, true, "remote, the cow within the farthest reach");
				s.placeAway(7.8);
				s.strikes(wrong, behind, false, "remote, the Stand past the farthest reach");
				s.placeAway(4.0);
				s.stand.updateStrengthMultipliers();
				s.check(wrong, "remote weakening at 4 blocks", s.stand.rangeEfficiency, 0.85F);
				s.remoteStrike(wrong, far, 0.718F);
				s.remoteStrike(wrong, near, 0.85F);
			}
			s.check(wrong, "remote strike factor with both settings off", StandMeleeReach.strikeFactor(s.stand, far), 1.0F);
			try (Setting strict = new Setting(STRICT, true)) {
				s.placeAway(3.0);
				s.stand.updateStrengthMultipliers();
				s.check(wrong, "remote weakening at 3 blocks, strict", s.stand.rangeEfficiency, 0.85F);
				s.remoteStrike(wrong, s.cow(4.0), 0.225F);
				s.strikes(wrong, s.cow(4.6), false, "remote, strict, the cow past F + 2");
			}
		}
		helper.assertTrue(wrong.isEmpty(), "Melee strike limits: " + String.join("; ", wrong));
		helper.succeed();
	}

	/*
	 * A Stand under remote control 12 blocks out stays there while the limit is off and comes back to 8 at once when it
	 * is turned on, though nothing moves it (a fake player's Stand is not moved by its client).
	 */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_melee_reach_rule_pull_back")
	public static void aStandAwayPastANewMeleeLimitComesBackWithoutMoving(GameTestHelper helper) {
		PullBackRun run = new PullBackRun(helper);
		helper.onEachTick(run::tick);
	}

	private static final class PullBackRun {
		final GameTestHelper helper;
		Scene scene;
		Setting limit;
		int ticks;
		double before;
		boolean done;

		PullBackRun(GameTestHelper helper) {
			this.helper = helper;
		}

		void tick() {
			if (done) {
				return;
			}
			try {
				if (scene == null) {
					scene = new Scene(helper, Body.THE_FOOL);
					scene.stand.setManuallyControlled(true);
					scene.placeAway(12.0);
					scene.stand.resetManualOffset();
					return;
				}
				if (++ticks == 3) {
					before = scene.stand.distanceTo(scene.user);
					limit = new Setting(LIMIT, true);
					return;
				}
				if (ticks < 6) {
					return;
				}
				double after = scene.stand.distanceTo(scene.user);
				boolean manual = scene.stand.isManuallyControlled();
				finish();
				helper.assertTrue(manual && Math.abs(before - 12.0D) < 1.0E-6D,
						"fixture: The Fool must stay 12 blocks out under remote control with the limit off: " + before
								+ ", manual " + manual);
				helper.assertTrue(Math.abs(after - StandMeleeReach.LIMITED_REACH) < 1.0E-4D,
						"The Fool 12 blocks out must come back to the limit's 8 at once: it is " + after);
				helper.succeed();
			}
			catch (RuntimeException | Error error) {
				finish();
				throw error;
			}
		}

		private void finish() {
			done = true;
			if (limit != null) {
				limit.close();
				limit = null;
			}
			if (scene != null) {
				scene.close();
				scene = null;
			}
		}
	}

	/*
	 * Star Platinum's Star Finger reaches by its own extension, not by the melee rule: with the limit on it goes as far as with
	 * the limit off. Its user's Stand speed is raised so that the finger goes past the limit's 8 blocks.
	 */
	@GameTest(template = "empty", timeoutTicks = 200, batch = "rotp_melee_reach_rule_star_finger")
	public static void starFingerKeepsItsOwnRangeUnderTheMeleeReachLimit(GameTestHelper helper) {
		StarFingerRun run = new StarFingerRun(helper);
		helper.onEachTick(run::tick);
	}

	private static final class StarFingerRun {
		final GameTestHelper helper;
		final double[] farthest = new double[2];
		Setting limit;
		FingerScene scene;
		int phase;
		int ticks;

		StarFingerRun(GameTestHelper helper) {
			this.helper = helper;
		}

		void tick() {
			if (phase > 1) {
				return;
			}
			try {
				if (scene == null) {
					limit = new Setting(LIMIT, phase == 1);
					scene = new FingerScene(helper);
					ticks = 0;
					return;
				}
				farthest[phase] = Math.max(farthest[phase], scene.fingerDistance());
				if (++ticks < 40) {
					return;
				}
				scene.close();
				scene = null;
				limit.close();
				limit = null;
				if (++phase == 2) {
					JojoMod.getLogger().info("MELEE-REACH-RULES star finger farthest off={} on={}", farthest[0], farthest[1]);
					helper.assertTrue(farthest[0] > StandMeleeReach.LIMITED_REACH
									&& Math.abs(farthest[0] - farthest[1]) < EPSILON,
							"Star Finger must reach past 8 blocks as far with the melee reach limit on as off: off "
									+ farthest[0] + ", on " + farthest[1]);
					helper.succeed();
				}
			}
			catch (RuntimeException | Error error) {
				phase = 2;
				if (scene != null) {
					scene.close();
				}
				if (limit != null) {
					limit.close();
				}
				throw error;
			}
		}
	}

	private static final class FingerScene implements AutoCloseable {
		private static final short KEY = 119;
		final FakePlayer user;
		final StandPower power;
		final StandType type;
		final StandEntity stand;

		FingerScene(GameTestHelper helper) {
			ServerLevel level = helper.getLevel();
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0.0D, 40.0D, 0.0D);
			user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MeleeReachStarFinger"));
			user.setGameMode(GameType.SURVIVAL);
			user.setNoGravity(true);
			user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			helper.assertTrue(level.addFreshEntity(user), "fixture: could not add the user");
			power = PowerClass.STAND.attachGet(user);
			type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "fixture: could not give Star Platinum");
			power.setResolveLevel(3);
			helper.assertTrue(type.summon(user, power), "fixture: could not summon Star Platinum");
			stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user, "fixture: Star Platinum is missing");
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.setCanFollowUser(false);
			stand.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			user.getAttribute(ModEntityAttributes.STAND_SPEED).setBaseValue(24.0D);
			StandEntity.updateStandStatAttributes(stand, user);
			stand.updateStrengthMultipliers();
			power.setStamina(power.getMaxStamina());
			LivingComponentAction.getComponent(stand).entityAim.setTarget(ActionTarget.EMPTY);
			var ability = power.getAbility("star_finger");
			var selected = power.updateAvailableMoves().getContextVariationContainer(ability);
			helper.assertTrue(selected != null && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
					"fixture: Star Finger cannot be pressed");
			BufferingState input = BufferingState.clickOnly();
			AbilityInput.keyPress(KEY, selected.ability, user, null, InputMethod.CLICK, 0, input, ability.getAbilityId());
			helper.assertTrue(input.isActionSuccess && stand.getCurStandAction() instanceof StarFingerInstance,
					"fixture: Star Finger did not start");
		}

		double fingerDistance() {
			double farthest = 0;
			for (SPStarFingerEntity finger : stand.level().getEntitiesOfClass(SPStarFingerEntity.class,
					new AABB(user.blockPosition()).inflate(32.0D), finger -> finger.getOwner() == stand)) {
				farthest = Math.max(farthest, finger.position().distanceTo(finger.getOriginPoint(1.0F)));
			}
			return farthest;
		}

		@Override
		public void close() {
			AbilityInput.keyRelease(KEY, user);
			for (SPStarFingerEntity finger : stand.level().getEntitiesOfClass(SPStarFingerEntity.class,
					new AABB(user.blockPosition()).inflate(32.0D), finger -> finger.getOwner() == stand)) {
				finger.discard();
			}
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}

	/** One of the server's melee settings, put back as it was. */
	private static final class Setting implements AutoCloseable {
		final ModConfigSpec.ConfigValue<Boolean> value;
		final boolean before;

		Setting(String key, boolean on) {
			value = JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", key));
			before = value.get();
			value.set(on);
		}

		@Override
		public void close() {
			value.set(before);
		}
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final Body body;
		final FakePlayer user;
		final EntityStandType type;
		final StandPower power;
		final StandEntity stand;
		final List<Cow> cows = new ArrayList<>();

		Scene(GameTestHelper helper, Body body) {
			this.helper = helper;
			this.body = body;
			ServerLevel level = helper.getLevel();
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0.0D, 40.0D, 0.0D);
			user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MeleeReachRules"));
			user.setGameMode(GameType.SURVIVAL);
			user.setNoGravity(true);
			user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			helper.assertTrue(level.addFreshEntity(user), "fixture: could not add the user");
			power = PowerClass.STAND.attachGet(user);
			type = body.type();
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "fixture: could not summon " + body);
			stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user, "fixture: the summoned " + body + " is missing");
			stand.setNoGravity(true);
		}

		void group(List<String> wrong, Group expected) {
			Group group = StandMeleeReachQuery.group(stand);
			if (group != expected || StandMeleeReach.isCloseRange(stand) != expected.usesStandRange()
					|| StandMeleeReach.usesMeleeReach(stand) != expected.isMelee()) {
				wrong.add(body + " is in " + group + ", not " + expected);
			}
		}

		void reach(List<String> wrong, double full, double base, double farthest, double remote) {
			check(wrong, "full-strength range", StandMeleeReachQuery.fullStrengthRange(stand, user), full);
			check(wrong, "base reach", StandMeleeReach.baseReach(stand, user), base);
			check(wrong, "farthest reach", StandMeleeReachQuery.farthestReach(stand, user, false), farthest);
			check(wrong, "remote reach", StandMeleeReachQuery.farthestReach(stand, user, true), remote);
		}

		// how far it goes under remote control with the beyond-range toggle off, then on
		void movement(List<String> wrong, double toggleOff, double toggleOn) {
			var settings = user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get());
			boolean before = settings.standMovesBeyondEffectiveRange;
			try {
				settings.standMovesBeyondEffectiveRange = false;
				check(wrong, "movement range, toggle off", stand.getMaxRangeForMovement(user), toggleOff);
				settings.standMovesBeyondEffectiveRange = true;
				check(wrong, "movement range, toggle on", stand.getMaxRangeForMovement(user), toggleOn);
			}
			finally {
				settings.standMovesBeyondEffectiveRange = before;
			}
		}

		// the Stand under remote control, moved the given blocks away, stops where its range ends (toggle on)
		void leash(List<String> wrong, double blocks, double stopsAt) {
			var settings = user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get());
			boolean before = settings.standMovesBeyondEffectiveRange;
			try {
				settings.standMovesBeyondEffectiveRange = true;
				stand.setManuallyControlled(true);
				stand.moveTo(user.getX(), user.getY(), user.getZ(), 0.0F, 0.0F);
				stand.move(MoverType.SELF, new Vec3(blocks, 0.0D, 0.0D));
				check(wrong, "remote leash", stand.distanceTo(user), stopsAt);
			}
			finally {
				stand.setManuallyControlled(false);
				settings.standMovesBeyondEffectiveRange = before;
			}
		}

		void strength(List<String> wrong, double distance, float expected) {
			placeAway(distance);
			check(wrong, "strength at " + distance, StandMeleeReach.remoteStrengthFactor(stand, user), expected);
		}

		void strike(List<String> wrong, double distance, boolean remote, float expected) {
			check(wrong, (remote ? "remote strike at " : "strike at ") + distance,
					StandMeleeReach.strikeStrength(stand, user, distance, remote), expected);
		}

		void placeAway(double distance) {
			stand.setPos(user.getX(), user.getY(), user.getZ() + distance);
		}

		// the Stand's current action is its punch, as a key press leaves it
		void punching() {
			Ability punch = power.getAbility("punch");
			helper.assertTrue(punch instanceof EntityActionType, "fixture: no punch action for " + body);
			EntityActionInstance action = ((EntityActionType) punch).initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			helper.assertTrue(action != null, "fixture: the punch did not start for " + body);
			LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(StandMeleeReach.isReachingAttack(LivingComponentAction.getCurEntityAction(stand)),
					"fixture: the punch is not the Stand's current reaching attack");
		}

		// a cow ahead at the user's eye height, z - 0.45 from the eyes
		Cow cow(double z) {
			Cow cow = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(cow != null, "fixture: could not create a cow");
			cow.setNoAi(true);
			cow.setNoGravity(true);
			cow.moveTo(user.getX(), user.getEyeY() - cow.getBbHeight() / 2.0D, user.getZ() + z, 0.0F, 0.0F);
			helper.assertTrue(helper.getLevel().addFreshEntity(cow), "fixture: could not add a cow");
			cows.add(cow);
			return cow;
		}

		void strikes(List<String> wrong, Cow cow, boolean expected, String what) {
			boolean struck = !StandEntityPunchAbility.validatePunchTarget(stand, new ActionTarget(cow)).isEmpty(helper.getLevel());
			if (struck != expected) {
				wrong.add(body + " " + what + ": the punch " + (struck ? "takes" : "does not take") + " the cow "
						+ StandMeleeReach.userDistance(user, cow) + " from the eyes, the Stand " + stand.distanceTo(user) + " out");
			}
		}

		// the share a remote punch deals in all: the Stand's own weakening times the strike's factor
		void remoteStrike(List<String> wrong, Cow cow, float expected) {
			check(wrong, "remote strike at a cow " + StandMeleeReach.userDistance(user, cow) + " from the eyes, the Stand "
					+ stand.distanceTo(user) + " out", stand.rangeEfficiency * StandMeleeReach.strikeFactor(stand, cow), expected);
		}

		void check(List<String> wrong, String what, double actual, double expected) {
			if (Math.abs(actual - expected) > 1.0E-5D) {
				wrong.add(body + " " + what + " is " + actual + ", not " + expected);
			}
		}

		@Override
		public void close() {
			cows.forEach(Cow::discard);
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
