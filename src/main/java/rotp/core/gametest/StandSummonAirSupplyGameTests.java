package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 changed nothing of a Stand user's breath when his Stand came out: his air under water ran out one a tick as
 * vanilla's, Stand or not. So it stays for every core Stand without an oxygen reserve (StandOxygenTanks; The World has
 * one, StandOxygenTankGameTests): each is summoned by a user whose eyes are in a sealed cell of water, and the user and
 * his Stand tick 60 times within one game tick.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSummonAirSupplyGameTests {
	private static final int TICKS = 60;

	private StandSummonAirSupplyGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCoreStandWithoutAnOxygenReserveLeavesItsUsersBreathAsIn116(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos feet = helper.absolutePos(new BlockPos(2, 4, 2));
		Map<BlockPos, BlockState> original = new LinkedHashMap<>();
		List<String> wrong = new ArrayList<>();
		List<String> withReserve = new ArrayList<>();
		int stands = 0;
		try {
			for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -1; dz <= 1; dz++) {
				BlockPos pos = feet.offset(dx, dy, dz);
				original.put(pos, level.getBlockState(pos));
				boolean inside = dx == 0 && dz == 0 && (dy == 0 || dy == 1);
				level.setBlock(pos, inside ? Blocks.WATER.defaultBlockState() : Blocks.GLASS.defaultBlockState(), 2);
			}
			Breath without = breathe(helper, feet, null);
			helper.assertTrue(without.eyesInWater && without.spent() == TICKS && without.max == 300 && without.oxygenBonus == 0,
					"Fixture: a user with no Stand does not lose one air a tick with his eyes in water: " + without);
			for (StandType type : JojoRegistries.DEFAULT_STANDS_REG) {
				if (!(type instanceof EntityStandType)) {
					continue;
				}
				if (StandOxygenTanks.has(type.getId())) {
					withReserve.add(type.getId().toString());
					continue;
				}
				stands++;
				Breath with = breathe(helper, feet, type);
				helper.assertTrue(with.summoned && with.eyesInWater, "Fixture: " + type.getId()
						+ " is not out or its user's eyes are not in water: " + with);
				if (with.spent() != without.spent() || with.max != without.max || with.oxygenBonus != without.oxygenBonus) {
					wrong.add(type.getId() + " " + with);
				}
			}
		}
		finally {
			original.forEach((pos, state) -> level.setBlock(pos, state, 2));
		}
		helper.assertTrue(stands >= 6 && withReserve.equals(List.of("jojo_ripples:the_world")), "Fixture: " + stands
				+ " core Stands with an entity and no oxygen reserve, and these with one: " + withReserve);
		helper.assertTrue(wrong.isEmpty(), "1.16 left a Stand user's breath under water as vanilla's, " + TICKS
				+ " air in " + TICKS + " ticks with 300 at most and no oxygen bonus; with these Stands out: "
				+ String.join("; ", wrong));
		helper.succeed();
	}

	private record Breath(boolean summoned, boolean eyesInWater, int start, int end, int max, double oxygenBonus) {
		int spent() {
			return start - end;
		}
	}

	private static Breath breathe(GameTestHelper helper, BlockPos feet, StandType type) {
		ServerLevel level = helper.getLevel();
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		StandPower power = null;
		try {
			user.moveTo(feet.getX() + 0.5D, feet.getY(), feet.getZ() + 0.5D, 0.0F, 0.0F);
			user.setNoGravity(true);
			helper.assertTrue(level.addFreshEntity(user), "Fixture: the user was not added");
			StandEntity stand = null;
			if (type != null) {
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Fixture: " + type.getId() + " was not granted");
				power.setStamina(power.getMaxStamina());
				helper.assertTrue(type.summon(user, power), "Fixture: " + type.getId() + " was not summoned");
				stand = power.getSummonedStandEntity();
			}
			user.setAirSupply(user.getMaxAirSupply());
			int start = user.getAirSupply();
			for (int i = 0; i < TICKS; i++) {
				level.tickNonPassenger(user);
				if (stand != null && !stand.isRemoved()) {
					level.tickNonPassenger(stand);
				}
			}
			return new Breath(type == null || power.isSummoned(), user.isEyeInFluid(FluidTags.WATER), start,
					user.getAirSupply(), user.getMaxAirSupply(), user.getAttributeValue(Attributes.OXYGEN_BONUS));
		}
		finally {
			if (power != null && power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
