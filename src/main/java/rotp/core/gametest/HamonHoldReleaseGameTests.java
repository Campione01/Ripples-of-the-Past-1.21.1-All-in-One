package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.hamon.HamonBlockContactEvent;
import rotp.core.api.hamon.HamonBlockContactEvent.Kind;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkill;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 held Sendo Overdrive (holdToFire(30, true)) and the S.Y.O. Barrage (holdToFire(60, false).holdType()) until the
 * key was released: holdDurationMax was Integer.MAX_VALUE, so PowerBaseImpl.tickHeldAction never fired them by
 * itself. The barrage's holdTick drained 1% of the max energy (NonStandPower.getMaxEnergy, at least 1) and ignored a
 * failed consume, and its energy check asked for nothing (energyCost 0, holdEnergyCost 0).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonHoldReleaseGameTests {
	private static final short KEY = 9;

	private HamonHoldReleaseGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void chargedSunlightYellowPunchContactsBlockOnce(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE.get());
				BlockContacts contacts = new BlockContacts(f, new BlockPos(2, 4, 4))) {
			f.sendCrosshairAim();
			EntityActionInstance action = f.start("sunlight_yellow_overdrive", true);
			f.tick(12);
			helper.assertTrue(action.getPhase() == ActionPhase.WINDUP && f.hamon.getEnergy() < f.hamon.getMaxEnergy(),
					"The single S.Y.O. punch did not charge");
			AbilityInput.keyRelease(KEY, f.user);
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM, "The charged punch did not fire");
			f.tick(3);
			helper.assertTrue(contacts.events.isEmpty(), "S.Y.O. contacted the block before the punch landed");
			f.tick(10);
			contacts.assertReceived(Kind.PUNCH, 1);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void sendoContactsRegisteredNeighbourOncePerWave(GameTestHelper helper) {
		BlockPos wall = new BlockPos(2, 4, 4);
		BlockState previous = helper.getBlockState(wall);
		try (Fixture f = new Fixture(helper, ModHamonSkills.SENDO_OVERDRIVE.get());
				BlockContacts contacts = new BlockContacts(f, wall.east())) {
			helper.setBlock(wall, Blocks.STONE.defaultBlockState());
			f.sendCrosshairAim();
			f.start("sendo_overdrive", true);
			f.tick(31);
			AbilityInput.keyRelease(KEY, f.user);
			f.tick(1);
			HamonSendoOverdriveEntity wave = newestWave(helper, f.area);
			helper.assertTrue(wave != null && !f.wavesBefore.contains(wave)
					&& helper.absolutePos(wall).equals(wave.getTargetedBlockPos()), "Sendo did not start on the stone");
			helper.assertTrue(contacts.events.isEmpty(), "Sendo contacted a block before any wave expanded");
			// The four radius-two waves start four ticks apart. Each crosses the half-block gap on its fourth tick.
			for (int tick = 0; tick < 40 && !wave.isRemoved(); tick++) {
				helper.getLevel().tickNonPassenger(wave);
				if (wave.tickCount >= 7 && wave.tickCount <= 19 && (wave.tickCount - 7) % 4 == 0) {
					contacts.assertReceived(Kind.WAVE, 1 + (wave.tickCount - 7) / 4);
				}
			}
			helper.assertTrue(wave.isRemoved(), "Sendo did not expire after the last wave");
			contacts.assertReceived(Kind.WAVE, 4);
		}
		finally {
			helper.setBlock(wall, previous);
		}
		helper.succeed();
	}

	private static final class BlockContacts implements AutoCloseable {
		final Fixture fixture;
		final BlockPos pos;
		final BlockState previous;
		final BlockState state = Blocks.CYAN_GLAZED_TERRACOTTA.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
		final List<HamonBlockContactEvent> events = new ArrayList<>();
		final Consumer<HamonBlockContactEvent> listener = events::add;

		BlockContacts(Fixture fixture, BlockPos cell) {
			this.fixture = fixture;
			pos = fixture.helper.absolutePos(cell);
			previous = fixture.helper.getBlockState(cell);
			HamonBlockContactEvent.register(state.getBlock());
			fixture.helper.setBlock(cell, state);
			NeoForge.EVENT_BUS.addListener(HamonBlockContactEvent.class, listener);
		}

		void assertReceived(Kind kind, int count) {
			GameTestHelper helper = fixture.helper;
			helper.assertTrue(events.size() == count, "Expected " + count + " " + kind + " contacts, got " + events.size());
			for (HamonBlockContactEvent event : events) {
				helper.assertTrue(event.getLevel() == helper.getLevel() && event.getUser() == fixture.user,
						kind + " contact had the wrong level or Hamon user");
				helper.assertTrue(event.getKind() == kind && event.getProjectile() == null
						&& pos.equals(event.getPos()) && state.equals(event.getState()),
						"Unexpected " + event.getKind() + " contact at " + event.getPos() + " with " + event.getState());
			}
		}

		@Override
		public void close() {
			NeoForge.EVENT_BUS.unregister(listener);
			fixture.helper.getLevel().setBlockAndUpdate(pos, previous);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void sendoHoldsFullChargeUntilRelease(GameTestHelper helper) {
		AABB area = sendoWall(helper);
		int wavesBefore = waves(helper, area);
		try (Fixture f = new Fixture(helper, ModHamonSkills.SENDO_OVERDRIVE.get())) {
			f.sendCrosshairAim();
			EntityActionInstance action = f.start("sendo_overdrive", true);
			f.tick(45);
			helper.assertTrue(f.component.getAction() == action && action.getPhase() == ActionPhase.WINDUP,
					"a held Sendo Overdrive fired by itself at its full charge: phase=" + action.getPhase());
			helper.assertTrue(waves(helper, area) == wavesBefore, "Sendo Overdrive sent its wave while still held");

			AbilityInput.keyRelease(KEY, f.user);
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM, "releasing the charged Sendo Overdrive did not fire it");
			f.tick(1);
			HamonSendoOverdriveEntity wave = newestWave(helper, area);
			helper.assertTrue(wave != null && waves(helper, area) > wavesBefore, "the released Sendo Overdrive sent no wave");
			// 1.16 heldRatio = (ticks held - 1) / 30, clamped: 45 held ticks make a full circle of sparks.
			helper.assertTrue(Math.abs(wave.sparksAngle - (float) Math.PI * 2.0F) < 0.001F,
					"45 held ticks must give the full spark circle: sparksAngle=" + wave.sparksAngle);
		}
		assertNoWaveLeft(helper, area, wavesBefore);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void sendoNoKeyFiresAtFullCharge(GameTestHelper helper) {
		AABB area = sendoWall(helper);
		int wavesBefore = waves(helper, area);
		try (Fixture f = new Fixture(helper, ModHamonSkills.SENDO_OVERDRIVE.get())) {
			f.sendCrosshairAim();
			EntityActionInstance action = f.start("sendo_overdrive", false);
			f.tick(30);
			helper.assertTrue(waves(helper, area) == wavesBefore, "Sendo Overdrive fired before its full charge");
			f.tick(1);
			// 1.16 sent the wave and was over in the same tick
			helper.assertTrue(waves(helper, area) > wavesBefore, "the unheld Sendo Overdrive sent no wave");
			helper.assertTrue(action.isOver(),
					"a Sendo Overdrive no key holds must fire at its full charge and be over: phase=" + action.getPhase());
		}
		assertNoWaveLeft(helper, area, wavesBefore);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void syoBarrageHoldsUntilReleaseWithoutEnergy(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE_BARRAGE.get())) {
			EntityActionAbility barrage = f.ability("sunlight_yellow_overdrive_barrage");
			f.hamon.setEnergy(0.0F);
			f.hamon.setBreathStability(0.0F);
			helper.assertTrue(barrage.checkSpecificConditions(f.power).isPositive(),
					"1.16 S.Y.O. Barrage asked for no energy, so it starts with no energy and no breath");
			f.hamon.setBreathStability(f.hamon.getMaxBreathStability());
			f.hamon.setEnergy(f.hamon.getMaxEnergy());

			EntityActionInstance action = f.start("sunlight_yellow_overdrive_barrage", true);
			f.tick(70);
			helper.assertTrue(f.component.getAction() == action && action.getPhase() == ActionPhase.WINDUP,
					"a held S.Y.O. Barrage fired by itself at its full charge: phase=" + action.getPhase());
			helper.assertTrue(f.hamon.getEnergy() < f.hamon.getMaxEnergy(), "the S.Y.O. Barrage charge drained no energy");

			f.hamon.setEnergy(0.0F);
			f.hamon.setBreathStability(0.0F);
			f.user.setAirSupply(f.user.getMaxAirSupply());
			f.tick(5);
			helper.assertTrue(!action.isOver() && action.getPhase() == ActionPhase.WINDUP,
					"1.16 ignored the failed consume: the barrage charge goes on with no energy and no breath");
			// The tick still asks for 1% of a max energy of at least 1, fails, and leaves the user out of breath.
			helper.assertTrue(f.user.getAirSupply() == 0,
					"the failed barrage consume did not put the user out of breath: air=" + f.user.getAirSupply());

			AbilityInput.keyRelease(KEY, f.user);
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM, "releasing the charged S.Y.O. Barrage did not fire it");
			f.tick(2);
			helper.assertTrue(f.component.getAction() == action && action.getPhase() == ActionPhase.PERFORM,
					"the released S.Y.O. Barrage was stopped for lack of energy: phase=" + action.getPhase());
			helper.assertTrue(action.userWalkSpeed == 0.0F,
					"1.16 kept the user still through the barrage: walk speed=" + action.userWalkSpeed);
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void syoBarrageNoKeyFiresAtFullCharge(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE_BARRAGE.get())) {
			EntityActionInstance action = f.start("sunlight_yellow_overdrive_barrage", false);
			f.tick(61);
			helper.assertTrue(f.component.getAction() == action && action.getPhase() == ActionPhase.PERFORM,
					"a S.Y.O. Barrage no key holds must fire at its full charge: phase=" + action.getPhase());
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void syoBarrageEarlyReleaseDoesNotFire(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE_BARRAGE.get())) {
			EntityActionInstance action = f.start("sunlight_yellow_overdrive_barrage", true);
			f.tick(40);
			AbilityInput.keyRelease(KEY, f.user);
			helper.assertTrue(action.isOver(), "a S.Y.O. Barrage released before 60 ticks must not fire: phase=" + action.getPhase());
			helper.succeed();
		}
	}

	/*
	 * 1.16 Sunlight Yellow Overdrive (holdToFire(10, true).holdType(40)) and Scarlet Overdrive (holdToFire(8, true)
	 * .holdType(32)) were never fired by PowerBaseImpl.tickHeldAction (getHoldDurationMax Integer.MAX_VALUE), and their
	 * onHoldTick drained min(max breath / 40 (32), energy) on every held tick for as long as the key was held, not only
	 * over the ticks that fill the charge: energy the user gets back after those ticks drains on, and the technique still
	 * waits for its release.
	 */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void syoAndScarletOverdriveDrainEnergyForAsLongAsTheyAreHeldAsIn116(GameTestHelper helper) {
		List<String> failures = new ArrayList<>();
		Object[][] rows = { { ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE.get(), "sunlight_yellow_overdrive", 40 },
				{ ModHamonSkills.SCARLET_OVERDRIVE.get(), "scarlet_overdrive", 32 } };
		for (Object[] row : rows) {
			String name = (String) row[1];
			int fullCharge = (Integer) row[2];
			try (Fixture f = new Fixture(helper, (HamonSkill) row[0])) {
				EntityActionInstance action = f.start(name, true);
				f.tick(fullCharge + 5);
				helper.assertTrue(f.component.getAction() == action && action.getPhase() == ActionPhase.WINDUP,
						"setup: the held " + name + " is not charging after " + (fullCharge + 5) + " ticks: " + action.getPhase());
				f.hamon.setEnergy(f.hamon.getMaxEnergy());
				float before = f.hamon.getEnergy();
				f.tick(4);
				float drained = before - f.hamon.getEnergy();
				float expected = 4 * f.hamon.getMaxBreathStability() / fullCharge;
				if (Math.abs(drained - expected) > 0.01F) {
					failures.add(name + " drained " + drained + " in 4 held ticks after its " + fullCharge + "-tick charge, 1.16's "
							+ expected);
				}
				if (f.component.getAction() != action || action.getPhase() != ActionPhase.WINDUP) {
					failures.add(name + " did not wait for its release: " + action.getPhase());
				}
				AbilityInput.keyRelease(KEY, f.user);
				if (action.getPhase() != ActionPhase.PERFORM) {
					failures.add(name + " released did not fire: " + action.getPhase());
				}
			}
		}
		helper.assertTrue(failures.isEmpty(), String.join("; ", failures));
		helper.succeed();
	}

	private static AABB sendoWall(GameTestHelper helper) {
		for (int y = 2; y <= 6; y++) {
			helper.setBlock(new BlockPos(2, y, 5), Blocks.STONE.defaultBlockState());
		}
		return new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(12.0D);
	}

	private static int waves(GameTestHelper helper, AABB area) {
		return helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, area).size();
	}

	// a wave outlives the test that sent it and, its user gone, hurts whatever stands in it, a neighbouring test's mobs too
	private static void assertNoWaveLeft(GameTestHelper helper, AABB area, int wavesBefore) {
		int left = waves(helper, area) - wavesBefore;
		helper.assertTrue(left <= 0, "Fixture: the test left " + left + " Sendo Overdrive wave(s) in the level");
	}

	private static HamonSendoOverdriveEntity newestWave(GameTestHelper helper, AABB area) {
		HamonSendoOverdriveEntity newest = null;
		for (HamonSendoOverdriveEntity wave : helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, area)) {
			if (newest == null || wave.getId() > newest.getId()) {
				newest = wave;
			}
		}
		return newest;
	}

	private static final class Fixture implements AutoCloseable {
		private final GameTestHelper helper;
		private final Player user;
		private final PlayerPower power;
		private final HamonData hamon;
		private final LivingComponentAction component;
		private final AABB area;
		private final List<HamonSendoOverdriveEntity> wavesBefore;

		private Fixture(GameTestHelper helper, HamonSkill skill) {
			this.helper = helper;
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			user.setYHeadRot(0.0F);
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Hamon hold test player");
			// the waves this user's Sendo Overdrive sends at a block within its reach go with it
			area = new AABB(user.blockPosition()).inflate(12.0D);
			wavesBefore = helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, area);
			power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.learnSkill(skill);
			helper.assertTrue(hamon.isSkillLearned(skill), "Could not grant " + skill);
			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxEnergy());
			component = LivingComponentAction.getComponent(user);
		}

		private EntityActionAbility ability(String name) {
			Ability found = power.getAbility(name);
			helper.assertTrue(found instanceof EntityActionAbility, "Missing registered " + name);
			return (EntityActionAbility) found;
		}

		private EntityActionInstance start(String name, boolean heldByKey) {
			EntityActionInstance action = ability(name).initActionOnAbilityUse(helper.getLevel(), user, user, null);
			component.setAction(action, user, SyncType.NO_SYNC);
			if (heldByKey) {
				EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
				input.heldKeys.put(KEY, new HeldInputEntry(KEY, 1L, PowerClass.PLAYER_POWER, action));
			}
			return action;
		}

		// the aim the client sends, its vanilla pick, which 1.16 took Sendo Overdrive's block from
		private void sendCrosshairAim() {
			component.entityAim.setTarget(ActionTarget.fromVanilla(user.pick(user.blockInteractionRange(), 1.0F, false)));
		}

		private void tick(int count) {
			// The real action lifecycle, without entity physics or passive Hamon regeneration.
			for (int tick = 0; tick < count; tick++) {
				user.tickCount++;
				component.tick();
			}
		}

		@Override
		public void close() {
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
			component.setAction(null, SyncType.NO_SYNC);
			user.removeAllEffects();
			for (HamonSendoOverdriveEntity wave : helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, area)) {
				if (!wavesBefore.contains(wave)) {
					wave.discard();
				}
			}
			user.discard();
		}
	}
}
