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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
	public static void smallBodyDiggingRequiresPowerForEachBlock(GameTestHelper helper) {
		var power = setting("smallBodyHumanBaselinePower");
		double previousPower = power.get();
		FakePlayer user = miner(helper);
		try {
			helper.assertTrue(power.getDefault() == 11 && setting("smallBodyHumanBaselineSpeed").getDefault() == 11,
					"Human power and speed should both default to B");
			resize(user, 0.5);
			helper.assertTrue(StandBlockBreaking.factor(user) == 0.5F, "Speed falls from B to D independently of power");
			blocked(helper, user, Blocks.DIRT);
			user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			user.detectEquipmentUpdates();
			blocked(helper, user, Blocks.STONE);
			blocked(helper, user, Blocks.STONE_SLAB);
			helper.setBlock(TARGET.below(), Blocks.STONE);
			// The lantern needs only D power. An iron pickaxe takes 3.5 * 30 / (6 * 0.5) ticks.
			dig(helper, user, Blocks.LANTERN, 35);
			power.set(9.0);
			blocked(helper, user, Blocks.LANTERN);
			power.set(10.0);
			dig(helper, user, Blocks.LANTERN, 35);
			power.set(16.0);
			dig(helper, user, Blocks.STONE_SLAB, 20);
			blocked(helper, user, Blocks.STONE);
			blocked(helper, user, Blocks.DIRT);

			// The 20% stat floor leaves exactly D power and E speed, even at 10% physical size.
			power.set(25.0);
			resize(user, 0.1);
			dig(helper, user, Blocks.LANTERN, 70);
		}
		finally {
			power.set(previousPower);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyHandDiggingUsesSpeedRankRatio(GameTestHelper helper) {
		var power = setting("smallBodyHumanBaselinePower");
		var speed = setting("smallBodyHumanBaselineSpeed");
		var rankE = setting("smallBodyBreakSpeedE");
		double previousPower = power.get();
		double previousSpeed = speed.get();
		double previousRankE = rankE.get();
		FakePlayer user = miner(helper);
		try {
			// Dirt takes 0.5 * 30 ticks. Stone without a pickaxe takes 1.5 * 100.
			resize(user, 1);
			dig(helper, user, Blocks.DIRT, 15);
			dig(helper, user, Blocks.STONE, 150);
			power.set(22.0);
			resize(user, 0.5);
			dig(helper, user, Blocks.DIRT, 30);
			dig(helper, user, Blocks.STONE, 300);

			// At the same body size, C to E gives 0.2 / 0.6, A to C gives 0.6 / 1, and A to A gives 1.
			speed.set(8.0);
			dig(helper, user, Blocks.DIRT, 45);
			speed.set(16.0);
			dig(helper, user, Blocks.DIRT, 25);
			speed.set(28.0);
			helper.assertTrue(StandBlockBreaking.factor(user) == 1, "An unchanged speed rank must not slow digging");
			dig(helper, user, Blocks.DIRT, 15);

			speed.set(8.0);
			rankE.set(1.0);
			helper.assertTrue(StandBlockBreaking.factor(user) == 1, "Setting E above C must not reward shrinking");
			dig(helper, user, Blocks.DIRT, 15);
		}
		finally {
			power.set(previousPower);
			speed.set(previousSpeed);
			rankE.set(previousRankE);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyPickaxeKeepsToolSpeed(GameTestHelper helper) {
		var power = setting("smallBodyHumanBaselinePower");
		double previousPower = power.get();
		FakePlayer user = miner(helper);
		try {
			user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			user.detectEquipmentUpdates();
			resize(user, 1);
			dig(helper, user, Blocks.STONE, 8);
			power.set(22.0);
			resize(user, 0.5);
			dig(helper, user, Blocks.STONE, 15);
			// Still D speed. A raw size multiplier would break the stone in 12 ticks.
			resize(user, 0.625);
			dig(helper, user, Blocks.STONE, 15);
		}
		finally {
			power.set(previousPower);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyDiggingSwitchRestoresLegacyAttribute(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Boolean> enabled = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyBlockBreaking"));
		boolean previousEnabled = enabled.get();
		FakePlayer user = miner(helper);
		try {
			helper.assertTrue(enabled.getDefault(), "Small-body digging should be enabled by default");
			resize(user, 0.1);
			blocked(helper, user, Blocks.DIRT);
			enabled.set(false);
			EntityBodyScaleApplier.tickLiving(user);
			helper.assertTrue(Math.abs(user.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) - 0.2) < 0.001,
					"Disabling rank checks should restore the 20% body attribute floor");
			dig(helper, user, Blocks.DIRT, 75);
			enabled.set(true);
			EntityBodyScaleApplier.tickLiving(user);
			helper.assertTrue(user.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1,
					"Re-enabling rank checks should remove the legacy attribute penalty");
			blocked(helper, user, Blocks.DIRT);
		}
		finally {
			enabled.set(previousEnabled);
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
			helper.assertTrue(StandBlockBreaking.factor(user) == 1, "Growth must not add a rank bonus");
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

	private static ModConfigSpec.ConfigValue<Double> setting(String key) {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("standBodyScale", key));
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

	private static void blocked(GameTestHelper helper, FakePlayer user, Block block) {
		helper.setBlock(TARGET, block);
		helper.assertBlockPresent(block, TARGET);
		BlockPos pos = helper.absolutePos(TARGET);
		var state = helper.getLevel().getBlockState(pos);
		var speed = NeoForge.EVENT_BUS.post(new PlayerEvent.BreakSpeed(user, state, 1, pos));
		// NeoForge returns -1 for a cancelled speed event, so progress can be negative.
		helper.assertTrue(speed.isCanceled() && state.getDestroyProgress(user, helper.getLevel(), pos) <= 0,
				"Insufficient power must prevent digging progress on " + block);
		// Bypass the progress clock to exercise the separate server BreakEvent guard.
		helper.assertTrue(!user.gameMode.destroyBlock(pos), "Server allowed a direct break of " + block);
		helper.assertBlockPresent(block, TARGET);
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
