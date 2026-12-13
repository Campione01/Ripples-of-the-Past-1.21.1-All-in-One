package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class SmallBodyDiggingGameTests {
	private static final BlockPos TARGET = new BlockPos(1, 2, 1);

	private SmallBodyDiggingGameTests() {}

	@GameTest(template = "empty")
	public static void smallBodyHandDiggingUsesRawScaleOnce(GameTestHelper helper) {
		FakePlayer user = miner(helper);
		try {
			// Dirt takes 0.5 * 30 ticks. Stone without a pickaxe takes 1.5 * 100.
			resize(user, 1);
			dig(helper, user, Blocks.DIRT, 15);
			dig(helper, user, Blocks.STONE, 150);
			resize(user, 0.5);
			dig(helper, user, Blocks.DIRT, 30);
			dig(helper, user, Blocks.STONE, 300);
			resize(user, 0.1);
			dig(helper, user, Blocks.DIRT, 150);
			dig(helper, user, Blocks.STONE, 1500);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyPickaxeKeepsToolSpeed(GameTestHelper helper) {
		FakePlayer user = miner(helper);
		try {
			user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			user.detectEquipmentUpdates();
			resize(user, 1);
			dig(helper, user, Blocks.STONE, 8);
			resize(user, 0.5);
			dig(helper, user, Blocks.STONE, 15);
			resize(user, 0.1);
			dig(helper, user, Blocks.STONE, 75);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyDiggingHonorsMinimumAndSwitch(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Boolean> enabled = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyBlockBreaking"));
		ModConfigSpec.ConfigValue<Double> minimum = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyMinBreakFactor"));
		boolean previousEnabled = enabled.get();
		double previousMinimum = minimum.get();
		FakePlayer user = miner(helper);
		try {
			helper.assertTrue(previousEnabled && previousMinimum == 0.05, "Unexpected small-body digging defaults");
			resize(user, 0.1);
			minimum.set(0.15);
			EntityBodyScaleApplier.tickLiving(user);
			dig(helper, user, Blocks.DIRT, 100);
			enabled.set(false);
			EntityBodyScaleApplier.tickLiving(user);
			// Disabling the new rule leaves the old 20% body attribute floor in force.
			dig(helper, user, Blocks.DIRT, 75);
		}
		finally {
			enabled.set(previousEnabled);
			minimum.set(previousMinimum);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyDiggingPreservesGrowthAndCreative(GameTestHelper helper) {
		FakePlayer user = miner(helper);
		try {
			resize(user, 0.1);
			resize(user, 1.5);
			dig(helper, user, Blocks.DIRT, 10);
			resize(user, 1);
			dig(helper, user, Blocks.DIRT, 15);
			user.setGameMode(GameType.CREATIVE);
			resize(user, 0.1);
			helper.assertTrue(user.isCreative() && StandBlockBreaking.factor(user) == 1, "Creative must be exempt");
			helper.setBlock(TARGET, Blocks.STONE);
			helper.assertBlockPresent(Blocks.STONE, TARGET);
			user.gameMode.handleBlockBreakAction(helper.absolutePos(TARGET), Action.START_DESTROY_BLOCK,
					Direction.UP, helper.getLevel().getMaxBuildHeight(), 1);
			helper.assertBlockPresent(Blocks.AIR, TARGET);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	private static FakePlayer miner(GameTestHelper helper) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SmallBodyMiner"));
		user.moveTo(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
		user.setGameMode(GameType.SURVIVAL);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the miner");
		return user;
	}

	private static void resize(FakePlayer user, double scale) {
		user.getAttribute(Attributes.SCALE).setBaseValue(scale);
		EntityBodyScaleApplier.tickLiving(user);
		user.setOnGround(true);
	}

	private static void dig(GameTestHelper helper, FakePlayer user, Block block, int expectedTicks) {
		helper.setBlock(TARGET, block);
		helper.assertBlockPresent(block, TARGET);
		BlockPos pos = helper.absolutePos(TARGET);
		int height = helper.getLevel().getMaxBuildHeight();
		user.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, Direction.UP, height, 1);
		// An early stop makes vanilla finish the break on its own clock at 100% progress.
		// The starting action counts as the first tick.
		user.gameMode.handleBlockBreakAction(pos, Action.STOP_DESTROY_BLOCK, Direction.UP, height, 2);
		int ticks = 1;
		while (!helper.getLevel().isEmptyBlock(pos) && ticks < expectedTicks + 1) {
			user.gameMode.tick();
			ticks++;
		}
		boolean broken = helper.getLevel().isEmptyBlock(pos);
		helper.assertTrue(broken && Math.abs(ticks - expectedTicks) <= 1,
				block + " at scale " + user.getScale() + " with " + user.getMainHandItem() + " expected "
						+ expectedTicks + " ticks (+/-1), " + (broken ? "broke at " : "still present at ") + ticks);
	}
}
