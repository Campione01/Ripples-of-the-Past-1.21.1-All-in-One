package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandOxygenTank;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The oxygen reserve of a Stand registered in StandOxygenTanks (the owner, R773, after Roundabout's The World): The
 * World's user breathes from it under water before his own air, his own air goes only once it is empty, it gives his air
 * back 4 a tick, it refills 4 a tick only with his air full and his eyes out of the water, it is there only while the
 * Stand is out and full again at each summon, water breathing and a bubble column take nothing from it, Respiration
 * keeps its chance, a setting of 0 is vanilla, and any registered Stand type gets one. Each scene ticks its user and his
 * Stand within one game tick, in sealed cells of water, of air and of a bubble column stacked over the test cell.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandOxygenTankGameTests {
	private static final List<String> SETTING = List.of("Stand settings", "standOxygenTankTicks");

	private StandOxygenTankGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theWorldsUserBreathesFromTheReserveFirst(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.water, 60);
			helper.assertTrue(s.tank().isActive() && s.tank().max() == 300 && s.tank().color() == StandOxygenTanks.THE_WORLD_GOLD,
					"The World out gives its user a gold reserve of 300: " + s);
			helper.assertTrue(s.user.getAirSupply() == 300 && s.tank().air() == 240,
					"under water the reserve goes first: 60 ticks must leave the user's 300 air and 240 in the reserve: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theUsersOwnAirGoesOnlyOnceTheReserveIsEmpty(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.water, 1);
			s.tank().setAirForTest(10);
			s.tick(s.water, 60);
			helper.assertTrue(s.tank().air() == 0 && s.user.getAirSupply() == 250,
					"a reserve of 10 lasts 10 ticks, then the user's own air goes, 50 in 50 ticks: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theReserveGivesTheUsersAirBack(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.water, 1);
			s.user.setAirSupply(100);
			int tank = s.tank().air();
			s.tick(s.water, 10);
			helper.assertTrue(s.user.getAirSupply() == 140 && s.tank().air() == tank - 50,
					"under water with 100 air the reserve gives 4 a tick and pays the 1 he breathes: 140 air and "
							+ (tank - 50) + " left: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theReserveRefillsOnlyWithFullAirOutOfTheWater(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.dry, 1);
			s.tank().setAirForTest(100);
			s.tick(s.dry, 10);
			helper.assertTrue(s.tank().air() == 140 && s.user.getAirSupply() == 300,
					"out of the water with full air the reserve refills 4 a tick: " + s);
			s.tick(s.water, 10);
			helper.assertTrue(s.tank().air() == 130 && s.user.getAirSupply() == 300,
					"under water it does not refill, it is breathed from: " + s);
			s.user.setAirSupply(200);
			s.tick(s.dry, 5);
			helper.assertTrue(s.tank().air() == 110 && s.user.getAirSupply() == 240,
					"out of the water short of air it gives 4 a tick beside vanilla's 4 and does not refill: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void thereIsNoReserveWhileTheStandIsAway(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.water, 1);
			s.unsummon();
			s.user.setAirSupply(300);
			s.tick(s.water, 60);
			helper.assertTrue(!s.tank().isActive() && s.user.getAirSupply() == 240,
					"with The World put away its user breathes his own air as vanilla's: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everySummonStartsTheReserveFull(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.tick(s.water, 1);
			s.tank().setAirForTest(100);
			s.unsummon();
			s.summon();
			s.tick(s.water, 1);
			helper.assertTrue(s.tank().air() == 299, "a new summon fills the reserve again: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void waterBreathingAndABubbleColumnTakeNothingFromTheReserve(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.user.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200));
			s.tick(s.water, 60);
			helper.assertTrue(s.tank().air() == 300 && s.user.getAirSupply() == 300,
					"with water breathing nothing is breathed from the reserve: " + s);
			s.user.removeEffect(MobEffects.WATER_BREATHING);
			s.tank().setAirForTest(100);
			s.tick(s.bubbles, 10);
			helper.assertTrue(s.tank().air() == 140 && s.user.getAirSupply() == 300,
					"in a bubble column the user breathes, and with full air the reserve refills: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void respirationKeepsItsChanceOnTheReserve(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "the_world")) {
			s.user.getAttribute(Attributes.OXYGEN_BONUS).addTransientModifier(new AttributeModifier(
					JojoMod.resLoc("oxygen_tank_test_respiration"), 1.0D, AttributeModifier.Operation.ADD_VALUE));
			s.tick(s.water, 200);
			int spent = 300 - s.tank().air();
			helper.assertTrue(s.user.getAirSupply() == 300 && spent > 60 && spent < 140,
					"an oxygen bonus of 1 halves what vanilla takes, from the reserve too: about 100 in 200 ticks, " + spent
							+ " spent: " + s);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSettingOfZeroIsVanilla(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Integer> setting = JojoModConfig.COMMON_SPEC.getValues().get(SETTING);
		helper.assertTrue(setting != null && setting.getDefault() == 300, "Fixture: standOxygenTankTicks defaults to 300");
		int previous = setting.get();
		try (Scene s = new Scene(helper, "the_world")) {
			setting.set(0);
			s.tick(s.water, 60);
			helper.assertTrue(!s.tank().isActive() && s.user.getAirSupply() == 240,
					"with the setting at 0 The World's user breathes as vanilla's: " + s);
		}
		finally {
			setting.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRegisteredStandTypeGetsAReserveAndAnUnregisteredOneNone(GameTestHelper helper) {
		var starPlatinum = JojoMod.resLoc("star_platinum");
		helper.assertTrue(!StandOxygenTanks.has(starPlatinum), "Fixture: Star Platinum has no reserve of its own");
		try {
			StandOxygenTanks.register(starPlatinum, 0x80123456);
			try (Scene s = new Scene(helper, "star_platinum")) {
				s.tick(s.water, 60);
				helper.assertTrue(s.tank().isActive() && s.tank().color() == 0x123456 && s.tank().air() == 240
						&& s.user.getAirSupply() == 300, "Star Platinum registered for the test gets the reserve: " + s);
			}
		}
		finally {
			StandOxygenTanks.unregister(starPlatinum);
		}
		try (Scene s = new Scene(helper, "star_platinum")) {
			s.tick(s.water, 60);
			helper.assertTrue(!s.tank().isActive() && s.user.getAirSupply() == 240,
					"unregistered again, Star Platinum's user breathes as vanilla's: " + s);
		}
		helper.succeed();
	}

	/** Three sealed two-block cells stacked over the test cell: water, air, a bubble column; a user with the Stand out. */
	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final BlockPos water;
		final BlockPos dry;
		final BlockPos bubbles;
		final Player user;
		final StandType type;
		final StandPower power;
		private final Map<BlockPos, BlockState> original = new LinkedHashMap<>();

		Scene(GameTestHelper helper, String stand) {
			this.helper = helper;
			level = helper.getLevel();
			water = helper.absolutePos(new BlockPos(2, 4, 2));
			dry = helper.absolutePos(new BlockPos(2, 8, 2));
			bubbles = helper.absolutePos(new BlockPos(2, 12, 2));
			cell(water, Blocks.WATER.defaultBlockState());
			cell(dry, Blocks.AIR.defaultBlockState());
			cell(bubbles, Blocks.BUBBLE_COLUMN.defaultBlockState());
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			user.moveTo(water.getX() + 0.5D, water.getY(), water.getZ() + 0.5D, 0.0F, 0.0F);
			user.setNoGravity(true);
			helper.assertTrue(level.addFreshEntity(user), "Fixture: the user was not added");
			type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(stand));
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Fixture: " + stand + " was not granted");
			summon();
			user.setAirSupply(user.getMaxAirSupply());
		}

		private void cell(BlockPos feet, BlockState fill) {
			for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -1; dz <= 1; dz++) {
				BlockPos pos = feet.offset(dx, dy, dz);
				original.putIfAbsent(pos, level.getBlockState(pos));
				boolean inside = dx == 0 && dz == 0 && (dy == 0 || dy == 1);
				level.setBlock(pos, inside ? fill : Blocks.GLASS.defaultBlockState(), 2);
			}
		}

		void summon() {
			power.setStamina(power.getMaxStamina());
			helper.assertTrue(type.summon(user, power) && power.getSummonedStandEntity() != null,
					"Fixture: " + type.getId() + " was not summoned");
		}

		void unsummon() {
			type.forceUnsummon(user, power);
			helper.assertTrue(!power.isSummoned(), "Fixture: " + type.getId() + " was not put away");
		}

		StandOxygenTank tank() {
			return power.getStandOxygenTank();
		}

		void tick(BlockPos cell, int ticks) {
			user.moveTo(cell.getX() + 0.5D, cell.getY(), cell.getZ() + 0.5D, 0.0F, 0.0F);
			user.setDeltaMovement(0.0D, 0.0D, 0.0D);
			for (int i = 0; i < ticks; i++) {
				level.tickNonPassenger(user);
				StandEntity stand = power.getSummonedStandEntity();
				if (stand != null && !stand.isRemoved()) {
					level.tickNonPassenger(stand);
				}
				user.moveTo(cell.getX() + 0.5D, cell.getY(), cell.getZ() + 0.5D, 0.0F, 0.0F);
			}
		}

		@Override
		public String toString() {
			return "user air " + user.getAirSupply() + ", reserve " + tank().air() + "/" + tank().max() + " colour "
					+ Integer.toHexString(tank().color()) + (power.isSummoned() ? ", Stand out" : ", Stand away");
		}

		@Override
		public void close() {
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
			original.forEach((pos, state) -> level.setBlock(pos, state, 2));
		}
	}
}
