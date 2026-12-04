package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.MotionTimeScale;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowPlayerGameTests {
	private static final String BATCH = "time_flow_player";
	private static final BlockPos FLOOR = new BlockPos(1, 1, 1);
	private static final BlockPos FEET = FLOOR.above();
	// Enough for the slowest rate's fluid drag, 0.546^(1/40) a tick, to settle a speed to a millionth.
	private static final int SETTLE_TICKS = 2000;

	private TimeFlowPlayerGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerGroundTravel(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			assertHorizontalTravel(helper, fixture, Blocks.AIR, "ground");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerMinimumRateFallsFromRest(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			ServerPlayer player = fixture.player;
			player.setPos(fixture.start.add(0.0, 5.0, 0.0));
			player.setOnGround(false);
			player.setDeltaMovement(Vec3.ZERO);
			fixture.setRate(TimeFlowFields.MIN_RATE);
			double before = player.getY();
			for (int tick = 0; tick < 4; tick++) {
				player.doTick();
			}
			helper.assertTrue(before - player.getY() > 1.0E-5, "Minimum-rate gravity could not move a player from rest");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerWaterTravel(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			// The depth-strider blend reads movement speed before applying the swim-speed attribute.
			fixture.player.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY).setBaseValue(1.0);
			// On the ground with full efficiency the water's drag is vanilla's blend, 0.546 a tick.
			assertFluidTravel(helper, fixture, Blocks.WATER, "water with movement efficiency", (double) 0.54600006F);
			double plain = fixture.settledPitchSwim(1.0F);
			helper.assertTrue(plain > 0.01, "Fixture: pitch did not drive downward swimming");
			assertClose(helper, "slowed pitch swimming", fixture.settledPitchSwim(0.5F), plain * 0.5);
			assertClose(helper, "accelerated pitch swimming", fixture.settledPitchSwim(2.0F), plain * 2.0);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerLavaTravel(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			assertFluidTravel(helper, fixture, Blocks.LAVA, "lava", 0.5);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerLadderClimb(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			helper.setBlock(FEET.south(), Blocks.STONE);
			helper.setBlock(FEET.above().south(), Blocks.STONE);
			helper.setBlock(FEET, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
			helper.setBlock(FEET.above(), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
			helper.assertTrue(fixture.player.onClimbable(), "Fixture: player is not touching the ladder");
			assertClimbSpeed(helper, fixture, "ladder");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerPowderSnowTravel(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			assertSinkStep(helper, fixture, Blocks.POWDER_SNOW);
			fixture.player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
			assertClimbSpeed(helper, fixture, "powder snow with leather boots");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerCobwebTravel(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			assertSinkStep(helper, fixture, Blocks.COBWEB);
			double plain = fixture.airborneStuckBlockStep(1.0F);
			helper.assertTrue(plain > 0.001, "Fixture: the player did not move horizontally in the web");
			assertClose(helper, "min-rate web horizontal travel", fixture.airborneStuckBlockStep(TimeFlowFields.MIN_RATE),
					plain * TimeFlowFields.MIN_RATE);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerMiningRetainsProgressAcrossRateChange(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			fixture.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_PICKAXE));
			BlockPos target = fixture.placeMiningBlock();
			fixture.setRate(4.0F);
			fixture.action(Action.START_DESTROY_BLOCK, target);
			for (int tick = 0; tick < 3; tick++) {
				fixture.player.gameMode.tick();
			}
			helper.assertTrue(fixture.level.getBlockState(target).is(Blocks.STONE), "Mining finished before the stop packet");

			// Four elapsed steps at 4x reach the native 70% stop threshold even after changing to 0.5x.
			fixture.setRate(0.5F);
			fixture.action(Action.STOP_DESTROY_BLOCK, target);
			helper.assertTrue(fixture.level.getBlockState(target).isAir(), "The stop packet lost mining progress earned at 4x");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerMiningDelaysEarlyStop(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			fixture.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_PICKAXE));
			BlockPos target = fixture.placeMiningBlock();
			fixture.setRate(2.0F);
			fixture.action(Action.START_DESTROY_BLOCK, target);
			fixture.action(Action.STOP_DESTROY_BLOCK, target);
			fixture.setRate(0.5F);
			for (int tick = 0; tick < 5; tick++) {
				fixture.player.gameMode.tick();
			}
			helper.assertTrue(fixture.level.getBlockState(target).is(Blocks.STONE), "The delayed path finished before its scaled duration");
			fixture.player.gameMode.tick();
			helper.assertTrue(fixture.level.getBlockState(target).isAir(), "The delayed path did not finish after five effective mining steps");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerAttackCooldownAccruesAtCurrentRate(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			ServerPlayer player = fixture.player;
			player.resetAttackStrengthTicker();
			fixture.setRate(0.5F);
			player.doTick();
			assertClose(helper, "half an attack tick", player.getAttackStrengthScale(0.0F), 0.1);
			player.doTick();
			assertClose(helper, "one attack tick", player.getAttackStrengthScale(0.0F), 0.2);
			fixture.setRate(2.0F);
			player.doTick();
			assertClose(helper, "three accrued attack ticks", player.getAttackStrengthScale(0.0F), 0.6);
			fixture.setRate(1.0F);
			player.doTick();
			assertClose(helper, "four accrued attack ticks", player.getAttackStrengthScale(0.0F), 0.8);

			var pig = helper.spawn(EntityType.PIG, FEET.north());
			float health = pig.getHealth();
			player.attack(pig);
			helper.assertTrue(pig.getHealth() < health, "Fixture: the native player attack did not hit");
			assertClose(helper, "the native attack reset its cooldown", player.getAttackStrengthScale(0.0F), 0.0);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerFoodCompletesOnce(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			ServerPlayer player = fixture.player;
			player.getFoodData().setFoodLevel(10);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
			fixture.setRate(4.0F);
			fixture.useMainHand();
			for (int tick = 0; tick < 7; tick++) {
				player.doTick();
			}
			helper.assertTrue(player.isUsingItem() && player.getUseItemRemainingTicks() == 4
					&& player.getMainHandItem().getCount() == 2, "The food finished before 32 use ticks");
			player.doTick();
			helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().getCount() == 1
					&& player.getFoodData().getFoodLevel() == 18, "The native food finish did not consume exactly one serving at 4x");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerBowReleaseUsesAccruedCharge(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			ServerPlayer player = fixture.player;
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			player.getInventory().add(new ItemStack(Items.ARROW));
			fixture.setRate(0.5F);
			fixture.useMainHand();
			player.doTick();
			helper.assertTrue(player.getTicksUsingItem() == 0, "A single half tick advanced bow use");
			player.doTick();
			helper.assertTrue(player.getTicksUsingItem() == 1, "The next half tick did not carry into bow use");
			fixture.setRate(4.0F);
			for (int tick = 0; tick < 4; tick++) {
				player.doTick();
			}
			helper.assertTrue(player.getTicksUsingItem() == 17, "Changing rate lost or rescored the earlier bow charge");
			fixture.action(Action.RELEASE_USE_ITEM, BlockPos.ZERO);
			var arrows = fixture.level.getEntitiesOfClass(Arrow.class, player.getBoundingBox().inflate(2),
					arrow -> arrow.getOwner() == player);
			helper.assertTrue(arrows.size() == 1 && !player.isUsingItem(), "The native release did not fire one arrow and end use");
			Arrow arrow = arrows.getFirst();
			try {
				helper.assertTrue(Math.abs(arrow.getDeltaMovement().length() - BowItem.getPowerForTime(17) * 3.0F) < 0.06,
						"The arrow did not use its server-side effective draw duration");
			}
			finally {
				arrow.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlayerStopsUsingReplacedItemOnSkippedTick(GameTestHelper helper) {
		try (PlayerFixture fixture = new PlayerFixture(helper)) {
			ServerPlayer player = fixture.player;
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			player.getInventory().add(new ItemStack(Items.ARROW));
			fixture.setRate(TimeFlowFields.MIN_RATE);
			fixture.useMainHand();
			player.doTick();
			helper.assertTrue(player.isUsingItem() && player.getTicksUsingItem() == 0,
					"The first minimum-rate tick advanced the bow");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			player.doTick();
			helper.assertTrue(!player.isUsingItem(), "The native held-stack check did not interrupt bow use");
		}
		helper.succeed();
	}

	private static void assertHorizontalTravel(GameTestHelper helper, PlayerFixture fixture, Block medium, String label) {
		fixture.fillMedium(medium);
		double plain = fixture.horizontalStep(medium, 1.0F);
		helper.assertTrue(plain > 0.005, "Fixture: no native movement in " + label);
		assertClose(helper, "slowed " + label, fixture.horizontalStep(medium, 0.5F), plain * 0.5);
		assertClose(helper, "accelerated " + label, fixture.horizontalStep(medium, 2.0F), plain * 2.0);
		assertClose(helper, "minimum-rate " + label, fixture.horizontalStep(medium, TimeFlowFields.MIN_RATE),
				plain * TimeFlowFields.MIN_RATE);
	}

	/**
	 * In a fluid a tick at rate r holds r vanilla ticks of its drag, and the push is raised to match: the first step from
	 * rest is r times vanilla's raised by MotionTimeScale.pushFactor, and the settled speed is r times vanilla's.
	 */
	private static void assertFluidTravel(GameTestHelper helper, PlayerFixture fixture, Block medium, String label,
			double drag) {
		fixture.fillMedium(medium);
		double plain = fixture.horizontalStep(medium, 1.0F);
		double settled = fixture.settledHorizontalStep(1.0F);
		helper.assertTrue(plain > 0.005 && settled > plain, "Fixture: no native movement in " + label);
		for (float rate : new float[] { 0.5F, 2.0F, TimeFlowFields.MIN_RATE }) {
			assertClose(helper, "first step at " + rate + " in " + label, fixture.horizontalStep(medium, rate),
					plain * rate * MotionTimeScale.pushFactor(drag, rate));
			assertClose(helper, "settled step at " + rate + " in " + label, fixture.settledHorizontalStep(rate),
					settled * rate);
		}
	}

	private static void assertClimbSpeed(GameTestHelper helper, PlayerFixture fixture, String medium) {
		double plain = fixture.climbSpeed(1.0F);
		helper.assertTrue(plain > 0.1, "Fixture: no native climb step for " + medium);
		assertClose(helper, "slowed " + medium + " climb", fixture.climbSpeed(0.5F), plain * 0.5);
		assertClose(helper, "accelerated " + medium + " climb", fixture.climbSpeed(2.0F), plain * 2.0);
		assertClose(helper, "minimum-rate " + medium + " climb", fixture.climbSpeed(TimeFlowFields.MIN_RATE),
				plain * TimeFlowFields.MIN_RATE);
	}

	private static void assertSinkStep(GameTestHelper helper, PlayerFixture fixture, Block block) {
		fixture.fillMedium(block);
		double plain = fixture.sinkStep(1.0F);
		helper.assertTrue(plain > 0.001, "Fixture: no downward travel through " + block);
		assertClose(helper, "slowed " + block + " sink", fixture.sinkStep(0.5F), plain * 0.5);
		assertClose(helper, "accelerated " + block + " sink", fixture.sinkStep(2.0F), plain * 2.0);
		assertClose(helper, "minimum-rate " + block + " sink", fixture.sinkStep(TimeFlowFields.MIN_RATE),
				plain * TimeFlowFields.MIN_RATE);
	}

	private static void assertClose(GameTestHelper helper, String label, double actual, double expected) {
		double tolerance = Math.max(1.0E-7, Math.abs(expected) * 0.001);
		helper.assertTrue(Math.abs(actual - expected) < tolerance, label + " should be " + expected + " but was " + actual);
	}

	private static final class PlayerFixture implements AutoCloseable {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final ServerPlayer player;
		private final EmbeddedChannel channel;
		private final Vec3 start;
		private UUID fieldId;
		private int sequence;

		private PlayerFixture(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			helper.setBlock(FLOOR, Blocks.STONE);
			start = Vec3.atBottomCenterOf(helper.absolutePos(FEET));
			GameProfile profile = new GameProfile(UUID.randomUUID(), "tf-player-test");
			player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			Connection transport = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(transport);
			player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
					CommonListenerCookie.createInitial(profile, false)) {
				@Override
				public void send(Packet<?> packet, PacketSendListener listener) {}
			};
			player.setPos(start);
			helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the server player");
			player.setGameMode(GameType.SURVIVAL);
			player.getAbilities().flying = false;
			player.setOnGround(true);
			player.connection.resetPosition();
		}

		private void setRate(float rate) {
			if (rate == 1.0F) {
				if (fieldId != null) {
					TimeFlowFields.remove(level.getServer(), fieldId);
					fieldId = null;
				}
				return;
			}
			Field field = new Field(JojoMod.resLoc("gametest_player_time_flow"),
					Scope.area(level.dimension(), player.chunkPosition(), 0), rate, entity -> entity == player);
			if (fieldId == null) {
				fieldId = TimeFlowFields.add(level.getServer(), field);
			}
			else {
				TimeFlowFields.update(level.getServer(), fieldId, field);
			}
		}

		private void fillMedium(Block block) {
			helper.setBlock(FEET, block);
			helper.setBlock(FEET.above(), block);
		}

		private void prepareTravel(float rate, double height, boolean onGround) {
			setRate(rate);
			Vec3 origin = start.add(0.0, height, 0.0);
			player.setPos(origin);
			player.setDeltaMovement(Vec3.ZERO);
			player.setJumping(false);
			player.doTick();
			player.setPos(origin);
			player.setDeltaMovement(Vec3.ZERO);
			player.setOnGround(onGround);
		}

		private double horizontalStep(Block medium, float rate) {
			prepareTravel(rate, 0.0, true);
			helper.assertTrue(player.isInWater() == (medium == Blocks.WATER) && player.isInLava() == (medium == Blocks.LAVA),
					"Fixture: wrong native fluid state for " + medium);
			player.travel(new Vec3(0.0, 0.0, 1.0));
			return player.getZ() - start.z;
		}

		// The step of a tick once the speed has settled: the position is put back each tick, the velocity kept.
		private double settledHorizontalStep(float rate) {
			prepareTravel(rate, 0.0, true);
			double step = 0.0;
			for (int tick = 0; tick < SETTLE_TICKS; tick++) {
				player.setPos(start);
				player.setOnGround(true);
				player.travel(new Vec3(0.0, 0.0, 1.0));
				step = player.getZ() - start.z;
			}
			return step;
		}

		private double settledPitchSwim(float rate) {
			// A block over the floor: a settled dive at twice the speed covers more than a quarter block a tick.
			prepareTravel(rate, 1.0, false);
			Vec3 origin = start.add(0.0, 1.0, 0.0);
			double step = 0.0;
			for (int tick = 0; tick < SETTLE_TICKS; tick++) {
				player.setPos(origin);
				player.setSwimming(true);
				player.setXRot(30.0F);
				player.travel(Vec3.ZERO);
				step = origin.y - player.getY();
			}
			player.setSwimming(false);
			player.setXRot(0.0F);
			return step;
		}

		private double climbSpeed(float rate) {
			prepareTravel(rate, 0.25, false);
			player.setJumping(true);
			player.travel(Vec3.ZERO);
			return player.getDeltaMovement().y;
		}

		private double sinkStep(float rate) {
			prepareTravel(rate, 0.4, false);
			player.move(MoverType.SELF, Vec3.ZERO);
			player.travel(Vec3.ZERO);
			double before = player.getY();
			player.travel(Vec3.ZERO);
			return before - player.getY();
		}

		private double airborneStuckBlockStep(float rate) {
			prepareTravel(rate, 0.4, false);
			player.move(MoverType.SELF, Vec3.ZERO);
			player.travel(new Vec3(0.0, 0.0, 1.0));
			return player.getZ() - start.z;
		}

		private BlockPos placeMiningBlock() {
			BlockPos target = FEET.north();
			helper.setBlock(target, Blocks.STONE);
			player.setOnGround(true);
			return helper.absolutePos(target);
		}

		private void action(Action action, BlockPos pos) {
			player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, pos, Direction.UP, ++sequence));
		}

		private void useMainHand() {
			player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
			helper.assertTrue(player.isUsingItem(), "Fixture: the game mode did not start item use");
		}

		@Override
		public void close() {
			setRate(1.0F);
			player.discard();
			channel.finishAndReleaseAll();
		}
	}
}
