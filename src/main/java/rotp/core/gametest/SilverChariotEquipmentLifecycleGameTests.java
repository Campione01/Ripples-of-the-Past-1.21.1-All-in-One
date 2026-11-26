package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.AfterimageEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.ArmoredStandStats;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SilverChariotEquipmentLifecycleGameTests {
	private SilverChariotEquipmentLifecycleGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierLaunchSelectsUnarmedLightAttackAndRecoveryRestoresIt(
			GameTestHelper helper) {
		Player user = FakePlayerFactory.get(helper.getLevel(),
				new GameProfile(UUID.randomUUID(), "ChariotUnarmed"));
		StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(
				JojoMod.resLoc("silver_chariot"));
		StandPower power = null;
		SCRapierEntity rapier = null;
		try {
			helper.assertTrue(standType != null, "Missing Silver Chariot Stand type");
			user.getAbilities().instabuild = false;
			Vec3 userPos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 3, 2)));
			user.moveTo(userPos.x, userPos.y, userPos.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(user),
					"Could not add Silver Chariot unarmed-input player");
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Silver Chariot");
			Ability armed = power.getAbility("light_attack");
			Ability unarmed = power.getAbility("no_rapier_light_attack");
			helper.assertTrue(armed != null && unarmed != null && armed != unarmed,
					"Light-attack variants are not distinct registered moveset abilities");
			helper.assertTrue(armed.isAbilityUnlocked(power) && unarmed.isAbilityUnlocked(power),
					"The starting light-attack skill did not unlock both variants");
			helper.assertTrue(power.updateAvailableMoves().getContextVariation("light_attack") == armed,
					"An unsummoned armed Stand selected the unarmed variation");
			helper.assertTrue(standType.summon(user, power), "Could not summon Silver Chariot");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Summoned Silver Chariot is missing");
			LivingComponentAction actionComponent = LivingComponentAction.getComponent(stand);
			actionComponent.setAction(null, SyncType.NO_SYNC);
			assertLightAttackSelection(helper, power, armed);
			stand.setArmsOnlyMode(true);
			assertLightAttackSelection(helper, power, armed);
			stand.setArmsOnlyMode(false);

			power.setResolveLevel(power.getMaxResolveLevel());
			power.getCurTypeData()._setSkillUnlocked("rapier_launch", true, false);
			Ability launchAbility = power.getAbility("rapier_launch");
			helper.assertTrue(launchAbility instanceof EntityActionType,
					"Rapier launch is not an entity action");
			EntityActionInstance launch = ((EntityActionType) launchAbility)
					.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			actionComponent.setAction(launch, user, SyncType.NO_SYNC);
			launch.actionPerformStart();
			actionComponent.setAction(null, SyncType.NO_SYNC);
			rapier = helper.getLevel().getEntitiesOfClass(SCRapierEntity.class,
					user.getBoundingBox().inflate(4.0D), entity -> entity.getOwner() == stand)
					.stream().findFirst().orElse(null);
			helper.assertTrue(rapier != null, "Actual launch did not create a rapier projectile");
			helper.assertTrue(!SilverChariotState.get(user).hasRapier()
					&& !stand.isSilverChariotRapierVisible(),
					"Actual launch did not publish matching attachment and tracked equipment flags");
			assertLightAttackSelection(helper, power, unarmed);
			helper.assertTrue(AbilityInput.withConditionCheck(armed, user),
					"Base light-attack input rejected the available unarmed variation");

			// A stale visual flag must never overrule authoritative server equipment state.
			stand.setSilverChariotRapierVisible(true);
			assertLightAttackSelection(helper, power, unarmed);
			stand.refreshSilverChariotStateAfterMutation(user);
			rapier.takeRapier(user);
			stand.refreshSilverChariotStateAfterMutation(user);
			helper.assertTrue(SilverChariotState.get(user).hasRapier()
					&& stand.isSilverChariotRapierVisible(),
					"Rapier recovery did not restore both equipment representations");
			assertLightAttackSelection(helper, power, armed);
			helper.succeed();
		}
		finally {
			if (rapier != null && !rapier.isRemoved()) {
				rapier.discard();
			}
			if (power != null && power.isSummoned() && standType != null) {
				standType.forceUnsummon(user, power);
			}
			user.discard();
		}
	}

	/*
	 * R773 (in-game check 2026-11-19): the afterimages the armor's removal leaves last as long as their Stand (lifespan -1).
	 * The armor back on, by whatever path, ends that Chariot's afterimages: the Disabler's answer at once; the state put
	 * back without a refresh (a rewind, another add-on) or reset as a summon resets it, by the Stand's next tick. A Chariot
	 * whose armor stays off keeps its own.
	 */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "silver_chariot_afterimages")
	public static void armorBackOnTakesItsChariotsAfterimagesAwayOnEveryPath(GameTestHelper helper) {
		ChariotAfterimages scene = new ChariotAfterimages(helper);
		helper.testInfo.addListener(scene);
		Player disabled = scene.armorOff(new BlockPos(1, 3, 1), "ChariotAfterimageDisabler");
		Player putBack = scene.armorOff(new BlockPos(1, 3, 7), "ChariotAfterimagePutBack");
		Player reset = scene.armorOff(new BlockPos(7, 3, 1), "ChariotAfterimageReset");
		Player stillOff = scene.armorOff(new BlockPos(7, 3, 7), "ChariotAfterimageStillOff");
		int[] count = new int[1];
		helper.startSequence()
				.thenExecute(() -> {
					count[0] = scene.afterimages(stillOff).size();
					for (Player user : List.of(disabled, putBack, reset, stillOff)) {
						helper.assertTrue(count[0] > 0 && scene.afterimages(user).size() == count[0],
								"Premise: the armor's removal left " + scene.afterimages(user).size() + " afterimages, the"
										+ " control " + count[0]);
					}
					SilverChariotState.get(putBack).setHasArmor(true);
					SilverChariotState.get(reset).resetEquipmentForSummon();
					StandEntity disabledStand = StandPower.get(disabled).getSummonedStandEntity();
					Zombie caster = EntityType.ZOMBIE.create(helper.getLevel());
					caster.moveTo(disabledStand.getX(), disabledStand.getY(), disabledStand.getZ(), 0.0F, 0.0F);
					StandNullificationEvent.post(caster, disabledStand.position(), 1.5D,
							ResourceLocation.fromNamespaceAndPath("geraddon", "disabler"));
					helper.assertTrue(SilverChariotState.get(disabled).hasArmor()
									&& disabledStand.isSilverChariotArmorVisible(),
							"Premise: the Disabler put the armor back on");
					helper.assertTrue(scene.afterimages(disabled).isEmpty(), "The Disabler put the armor back on, but "
							+ scene.afterimages(disabled).size() + " afterimages of that Chariot stayed");
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(scene.afterimages(putBack).isEmpty(), "The armor put back on without a refresh left "
							+ scene.afterimages(putBack).size() + " afterimages after the Stand's tick");
					helper.assertTrue(scene.afterimages(reset).isEmpty(), "The armor reset as a summon resets it left "
							+ scene.afterimages(reset).size() + " afterimages after the Stand's tick");
					helper.assertTrue(scene.afterimages(stillOff).size() == count[0]
									&& !SilverChariotState.get(stillOff).hasArmor(),
							"A Chariot whose armor stays off lost its afterimages: " + scene.afterimages(stillOff).size()
									+ " of " + count[0]);
					scene.close();
				})
				.thenSucceed();
	}

	private static final class ChariotAfterimages implements GameTestListener {
		private final GameTestHelper helper;
		private final StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("silver_chariot"));
		private final List<Player> users = new ArrayList<>();
		private boolean closed;

		private ChariotAfterimages(GameTestHelper helper) {
			this.helper = helper;
		}

		// Silver Chariot summoned, its armor taken off through its own action (whose perform adds the afterimages)
		private Player armorOff(BlockPos relative, String name) {
			helper.assertTrue(standType != null, "Missing Silver Chariot Stand type");
			Player user = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			user.getAbilities().instabuild = false;
			Vec3 pos = Vec3.atCenterOf(helper.absolutePos(relative));
			user.moveTo(pos.x, pos.y, pos.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add " + name);
			users.add(user);
			StandPower power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
					== StandPowerTransitions.Status.APPLIED && standType.summon(user, power),
					"Could not summon Silver Chariot for " + name);
			power.setResolveLevel(power.getMaxResolveLevel());
			StandEntity stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			Ability takeOff = power.getAbility("take_off_armor");
			helper.assertTrue(takeOff instanceof EntityActionAbility, "Silver Chariot has no take_off_armor");
			EntityActionInstance action = ((EntityActionAbility) takeOff)
					.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			LivingComponentAction slot = LivingComponentAction.getComponent(stand);
			slot.setAction(action, user, SyncType.NO_SYNC);
			for (int tick = 0; tick < 40 && stand.isSilverChariotArmorVisible() && !action.isOver(); tick++) {
				slot.tick();
			}
			slot.setAction(null, SyncType.NO_SYNC);
			helper.assertTrue(!SilverChariotState.get(user).hasArmor() && !stand.isSilverChariotArmorVisible(),
					"take_off_armor did not take the armor off for " + name);
			return user;
		}

		private List<AfterimageEntity> afterimages(Player user) {
			StandEntity stand = StandPower.get(user).getSummonedStandEntity();
			return stand == null ? List.of() : helper.getLevel().getEntitiesOfClass(AfterimageEntity.class,
					stand.getBoundingBox().inflate(8.0D), afterimage -> afterimage.getOriginEntity() == stand
							&& !afterimage.isRemoved());
		}

		private void close() {
			if (closed) {
				return;
			}
			closed = true;
			for (Player user : users) {
				StandPower power = StandPower.get(user);
				for (AfterimageEntity afterimage : afterimages(user)) {
					afterimage.discard();
				}
				if (power != null && power.isSummoned()) {
					standType.forceUnsummon(user, power);
				}
				user.discard();
			}
		}

		@Override public void testStructureLoaded(GameTestInfo info) {}
		@Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) { close(); }
	}

	private static void assertLightAttackSelection(GameTestHelper helper, StandPower power, Ability expected) {
		// Each equipment phase is a new power tick; moves are intentionally cached within one tick.
		power.tick();
		AvailableAbilities available = power.updateAvailableMoves();
		helper.assertTrue(available.getContextVariation("light_attack") == expected,
				"Base light-attack input did not resolve to " + expected.name());
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void freshSummonRestoresArmorAndLostRapier(
			GameTestHelper helper) {
		Player user = FakePlayerFactory.get(
				helper.getLevel(), new GameProfile(
						UUID.fromString("6ad5bb00-a65e-43fc-9815-9b5073dace03"),
						"SilverChariotEquipment"));
		StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(
				JojoMod.resLoc("silver_chariot"));
		StandPower power = null;
		try {
			helper.assertTrue(standType != null,
					"Missing Silver Chariot Stand type");
			helper.assertTrue(helper.getLevel().addFreshEntity(user),
					"Could not add Silver Chariot equipment test player");
			power = PowerClass.STAND.attachGet(user);
			StandPowerTransitions.Result inserted = StandPowerTransitions.insert(
					power, new StandInstance(standType));
			helper.assertTrue(
					inserted.status() == StandPowerTransitions.Status.APPLIED,
					"Could not grant Silver Chariot: " + inserted.status());
			helper.assertTrue(standType.summon(user, power),
					"Could not summon Silver Chariot");

			StandEntity firstStand = power.getSummonedStandEntity();
			helper.assertTrue(firstStand != null,
					"First Silver Chariot entity is missing");
			SilverChariotState state = SilverChariotState.get(user);
			state.setHasArmor(false);
			state.setHasRapier(false);
			state.incrementTicksAfterArmorRemoval();
			state.setArmoredStats(new ArmoredStandStats(
					standType.getStandStats(), 0.0D, false));
			firstStand.refreshSilverChariotStateAfterMutation(user);
			helper.assertTrue(!firstStand.isSilverChariotArmorVisible()
					&& !firstStand.isSilverChariotRapierVisible(),
					"Silver Chariot equipment-loss fixture did not apply");

			SCRapierEntity lostRapier = new SCRapierEntity(
					firstStand, helper.getLevel());
			lostRapier.copyPosition(firstStand);
			helper.assertTrue(helper.getLevel().addFreshEntity(lostRapier),
					"Could not add the lost rapier fixture");
			standType.forceUnsummon(user, power);
			helper.assertTrue(!power.isSummoned() && firstStand.isRemoved(),
					"First Silver Chariot did not fully unsummon");
			lostRapier.tick();
			helper.assertTrue(lostRapier.isRemoved(),
					"Rapier owned by the old Stand survived its owner");

			helper.assertTrue(standType.summon(user, power),
					"Could not resummon Silver Chariot");
			StandEntity secondStand = power.getSummonedStandEntity();
			helper.assertTrue(secondStand != null && !secondStand.is(firstStand),
					"Resummon did not create a fresh Silver Chariot entity");
			helper.assertTrue(state.hasArmor() && state.hasRapier(),
					"Fresh summon did not restore armor and rapier state");
			helper.assertTrue(state.ticksAfterArmorRemoval() == 0,
					"Fresh summon retained the armor-removal timer");
			helper.assertTrue(state.armoredStats() == null,
					"Fresh summon retained stripped armor stats");
			helper.assertTrue(secondStand.isSilverChariotArmorVisible()
					&& secondStand.isSilverChariotRapierVisible(),
					"Fresh Silver Chariot did not publish restored equipment flags");
			helper.succeed();
		}
		finally {
			if (power != null && power.isSummoned() && standType != null) {
				standType.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
