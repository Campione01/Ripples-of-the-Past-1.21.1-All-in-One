package rotp.core.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.gametest.TimeFlowSyncedBodies.Twin;
import rotp.core.subsystems.time.TimeFlowItemUse;
import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.time.TimeFlowProgress;

/**
 * What a client shows of a field player's actions (the draw of a bow, a meal, the attack cooldown, the cracks of a
 * block) is its own count, kept at the rate the server syncs. Here the client's body counts beside the server's
 * player through changing rates: the two counts must agree every tick, the drawn progress must run on without a step
 * across each change, nothing may be scaled twice, and nothing may be left over when the action ends.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowClientProgressGameTests {
	private static final String BATCH = "time_flow_client_progress";
	private static final float MIN = TimeFlowFields.MIN_RATE;

	private TimeFlowClientProgressGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientReadsItsRatesFromTheSyncedModifiers(GameTestHelper helper) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			ServerPlayer server = bodies.server;
			Twin twin = bodies.twin;
			helper.assertTrue(TimeFlowPlayerActions.motionRate(twin) == 1.0F && TimeFlowPlayerActions.actionRate(twin) == 1.0F
					&& Float.isNaN(EntityTimeRates.fieldRate(Channel.MOTION, twin)),
					"A client's body had a rate before the server sent one");

			for (float rate : new float[] { 4.0F, MIN, 0.3F, 8.0F }) {
				bodies.setRate(rate);
				bodies.tickServer();
				bodies.deliver(bodies.drain());
				helper.assertTrue(TimeFlowPlayerActions.motionRate(twin) == rate
						&& TimeFlowPlayerActions.actionRate(twin) == rate, "The synced modifiers did not give the rate "
								+ rate + " back exactly: " + TimeFlowPlayerActions.motionRate(twin) + ", "
								+ TimeFlowPlayerActions.actionRate(twin));
				for (Channel channel : new Channel[] { Channel.MOTION, Channel.BEING, Channel.STAND_ACTIONS }) {
					helper.assertTrue(EntityTimeRates.rate(channel, twin) == EntityTimeRates.rate(channel, server)
							&& EntityTimeRates.fieldRate(channel, twin) == rate
							&& EntityTimeRates.governs(channel, twin, TimeFlowFields.OWNER),
							"The client's " + channel + " rate at " + rate + " is not the server's: "
									+ EntityTimeRates.rate(channel, twin));
				}
				helper.assertTrue(Float.isNaN(EntityTimeRates.fieldRate(Channel.ENTITY_TICK, twin)),
						"A player has no entity tick rate");
				// The attribute values already hold the rate once: the client adds nothing to them.
				for (Holder<Attribute> attribute : List.of(Attributes.MOVEMENT_SPEED, NeoForgeMod.SWIM_SPEED,
						Attributes.GRAVITY, Attributes.JUMP_STRENGTH, Attributes.BLOCK_BREAK_SPEED)) {
					helper.assertTrue(twin.getAttributeValue(attribute) == server.getAttributeValue(attribute),
							attribute.getRegisteredName() + " differs on the client at " + rate);
				}
				helper.assertTrue(Math.abs(twin.getAttributeValue(Attributes.MOVEMENT_SPEED)
						- twin.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * rate) < 1.0E-9,
						"The walking speed holds the rate more or less than once");
			}
			// A client of a remote server has no field of its own to tell it that rates are worth asking.
			TimeFlowPlayerActions.forgetSyncedRates();
			helper.assertTrue(!TimeFlowPlayerActions.syncedRatesSeen(), "Fixture: the seen rates were not forgotten");
			helper.assertTrue(TimeFlowPlayerActions.actionRate(twin) == 8.0F && TimeFlowPlayerActions.syncedRatesSeen()
					&& EntityTimeRates.hasProviders(), "A synced rate did not make the rates worth asking");

			// Each channel has its own carrier.
			twin.getAttribute(Attributes.BLOCK_BREAK_SPEED).removeModifiers();
			helper.assertTrue(TimeFlowPlayerActions.motionRate(twin) == 8.0F && TimeFlowPlayerActions.actionRate(twin) == 1.0F
					&& EntityTimeRates.rate(Channel.STAND_ACTIONS, twin) == 1.0F,
					"The action rate was read from the walking speed");

			bodies.setRate(1.0F);
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			helper.assertTrue(TimeFlowPlayerActions.motionRate(twin) == 1.0F
					&& twin.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().isEmpty()
					&& twin.getAttribute(Attributes.GRAVITY).getModifiers().isEmpty(),
					"The client kept a rate after the field was gone");

			// A modifier of no possible rate moves nobody, and one on a player the server holds is not a synced rate.
			AttributeInstance speed = twin.getAttribute(Attributes.MOVEMENT_SPEED);
			speed.addTransientModifier(fieldModifier(-1.0));
			helper.assertTrue(TimeFlowPlayerActions.motionRate(twin) == 1.0F
					&& TimeFlowPlayerActions.appliedMovementMultiplier(twin) == 1.0F, "A rate of zero was taken from the wire");
			Player held = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			held.getAttribute(Attributes.MOVEMENT_SPEED).addTransientModifier(fieldModifier(3.0));
			helper.assertTrue(TimeFlowPlayerActions.motionRate(held) == 1.0F
					&& EntityTimeRates.rate(Channel.MOTION, held) == 1.0F,
					"A player the server holds read its rate from a modifier");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientHearsOfARateInTheTickThatSetsIt(GameTestHelper helper) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			bodies.tickServer();
			helper.assertTrue(bodies.attributePackets(bodies.drain()) == 0, "A player in no field was sent attributes");

			bodies.setRate(2.0F);
			bodies.server.doTick();
			List<Packet<?>> motion = bodies.drain();
			helper.assertTrue(bodies.attributePackets(motion) == 1 && carries(motion, Attributes.MOVEMENT_SPEED, 2.0)
					&& carries(motion, NeoForgeMod.SWIM_SPEED, 2.0) && carries(motion, Attributes.GRAVITY, 4.0)
					&& carried(motion, Attributes.JUMP_STRENGTH) != null,
					"The tick that set the motion rate did not send it to the player");
			bodies.server.gameMode.tick();
			List<Packet<?>> mining = bodies.drain();
			helper.assertTrue(bodies.attributePackets(mining) == 1 && carries(mining, Attributes.BLOCK_BREAK_SPEED, 2.0),
					"The tick that set the action rate did not send it to the player");

			bodies.tickServer();
			helper.assertTrue(bodies.attributePackets(bodies.drain()) == 0, "An unchanged rate was sent again");

			bodies.setRate(MIN);
			bodies.tickServer();
			List<Packet<?>> slowed = bodies.drain();
			helper.assertTrue(bodies.attributePackets(slowed) == 2 && carries(slowed, Attributes.MOVEMENT_SPEED, MIN)
					&& carries(slowed, Attributes.BLOCK_BREAK_SPEED, MIN), "A changed rate was not sent at once");

			bodies.setRate(1.0F);
			bodies.tickServer();
			List<Packet<?>> left = bodies.drain();
			helper.assertTrue(bodies.attributePackets(left) == 2 && carried(left, Attributes.MOVEMENT_SPEED) == null
					&& carried(left, Attributes.BLOCK_BREAK_SPEED) == null && sends(left, Attributes.MOVEMENT_SPEED)
					&& sends(left, Attributes.BLOCK_BREAK_SPEED), "Leaving the field did not clear the rate at once");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientBowDrawKeepsPaceAndRunsOn(GameTestHelper helper) {
		float[] rates = { 0.5F, 0.5F, 0.5F, 4.0F, 4.0F, MIN, MIN, MIN, 1.0F, 1.0F, 0.3F, 0.3F, 0.3F, 0.3F, 8.0F, 1.0F, 2.0F };
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			ServerPlayer server = bodies.server;
			Twin twin = bodies.twin;
			for (Player body : List.of(server, twin)) {
				body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
				body.getInventory().add(new ItemStack(Items.ARROW));
			}
			bodies.setRate(rates[0]);
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			twin.tick();
			server.gameMode.useItem(server, bodies.level, server.getMainHandItem(), InteractionHand.MAIN_HAND);
			twin.startUsingItem(InteractionHand.MAIN_HAND);
			helper.assertTrue(server.isUsingItem() && twin.isUsingItem(), "Fixture: the bows are not drawn");

			double drawn = 0.0;
			for (int tick = 0; tick < rates.length; tick++) {
				float rate = rates[tick];
				bodies.setRate(rate);
				bodies.tickServer();
				bodies.deliver(bodies.drain());
				twin.tick();
				helper.assertTrue(twin.getTicksUsingItem() == server.getTicksUsingItem(), "The client drew the bow to "
						+ twin.getTicksUsingItem() + " ticks in tick " + tick + ", the server to " + server.getTicksUsingItem());

				// The frames after a tick go from where the last ones ended to where this tick got, the rate apart.
				double from = drawnAt(twin, 0.0F);
				double to = drawnAt(twin, 1.0F);
				helper.assertTrue(Math.abs(from - drawn) < 1.0E-4, "The drawn bow stepped from " + drawn + " to " + from
						+ " in tick " + tick + " at rate " + rate);
				helper.assertTrue(Math.abs(to - from - rate) < 1.0E-4 && Math.abs(drawnAt(twin, 0.5F) - (from + to) / 2) < 1.0E-4,
						"The frames of tick " + tick + " drew " + (to - from) + " use ticks at rate " + rate);
				drawn = to;
			}
			double total = 0.0;
			for (float rate : rates) {
				total += rate;
			}
			helper.assertTrue(Math.abs(drawn - total) < 1.0E-3 && twin.getTicksUsingItem() == (int) (total + 1.0E-4),
					"The draw came to " + drawn + " use ticks, not the " + total + " of its rates");

			server.connection.handlePlayerAction(new ServerboundPlayerActionPacket(Action.RELEASE_USE_ITEM, BlockPos.ZERO,
					Direction.DOWN, 1));
			twin.releaseUsingItem();
			helper.assertTrue(!server.isUsingItem() && !twin.isUsingItem() && partial(twin, 0.3F) == 0.3F,
					"The released bow left a fraction or a rate behind");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientMealEndsWithTheServersAndLeavesNothing(GameTestHelper helper) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			ServerPlayer server = bodies.server;
			Twin twin = bodies.twin;
			for (Player body : List.of(server, twin)) {
				body.getFoodData().setFoodLevel(10);
				body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
			}
			// 32 use ticks: 12 ticks at 1.5 take 18 of them, 28 at a quarter 7 more, then 4 a tick.
			float[] rates = new float[12 + 28 + 2];
			java.util.Arrays.fill(rates, 0, 12, 1.5F);
			java.util.Arrays.fill(rates, 12, 40, 0.25F);
			java.util.Arrays.fill(rates, 40, 42, 4.0F);
			bodies.setRate(rates[0]);
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			twin.tick();
			server.gameMode.useItem(server, bodies.level, server.getMainHandItem(), InteractionHand.MAIN_HAND);
			twin.startUsingItem(InteractionHand.MAIN_HAND);

			int finished = -1;
			for (int tick = 0; tick < rates.length && finished < 0; tick++) {
				bodies.setRate(rates[tick]);
				bodies.tickServer();
				List<Packet<?>> packets = bodies.drain();
				if (!server.isUsingItem()) {
					finished = tick;
					// The client's own count is where the server's was when it finished: no bite is missing or left.
					helper.assertTrue(twin.isUsingItem() && twin.getUseItemRemainingTicks() <= 4,
							"The client's meal was not at its end when the server's finished: "
									+ twin.getUseItemRemainingTicks() + " ticks left");
				}
				bodies.deliver(packets);
				twin.tick();
				if (finished < 0) {
					helper.assertTrue(twin.getUseItemRemainingTicks() == server.getUseItemRemainingTicks(),
							"The client's meal had " + twin.getUseItemRemainingTicks() + " ticks left in tick " + tick
									+ ", the server's " + server.getUseItemRemainingTicks());
				}
			}
			helper.assertTrue(finished == 41, "The meal of 32 use ticks finished in tick " + finished);
			helper.assertTrue(!twin.isUsingItem() && twin.getMainHandItem().getCount() == 1
					&& server.getMainHandItem().getCount() == 1 && partial(twin, 0.6F) == 0.6F,
					"The finished meal left a use, a serving or a fraction behind on the client");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientDropsTheUseOfASwappedItem(GameTestHelper helper) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			Twin twin = bodies.twin;
			twin.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			twin.getInventory().add(new ItemStack(Items.ARROW));
			bodies.setRate(0.3F);
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			twin.tick();
			twin.startUsingItem(InteractionHand.MAIN_HAND);
			twin.tick();
			twin.tick();
			helper.assertTrue(twin.isUsingItem() && twin.getTicksUsingItem() == 0 && partial(twin, 1.0F) != 1.0F,
					"Fixture: two ticks at 0.3 should hold a fraction of a use tick");
			// The third tick at 0.3 advances nothing either, and still sees that the hand holds something else.
			twin.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			twin.tick();
			helper.assertTrue(!twin.isUsingItem() && partial(twin, 1.0F) == 1.0F,
					"The use of a swapped item went on, or its fraction stayed");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientForgetsAUseTheServerEnded(GameTestHelper helper) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			Twin twin = bodies.twin;
			twin.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			twin.getInventory().add(new ItemStack(Items.ARROW));
			bodies.setRate(0.3F);
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			twin.tick();
			twin.startUsingItem(InteractionHand.MAIN_HAND);
			twin.tick();
			twin.tick();
			helper.assertTrue(twin.isUsingItem() && partial(twin, 0.5F) != 0.5F,
					"Fixture: two ticks at 0.3 should hold a fraction of a use tick");
			// A client's copy of a player stops using when the server's flag says so, without the stop a release makes.
			twin.endUseBySyncedFlag();
			helper.assertTrue(!twin.isUsingItem() && partial(twin, 0.5F) != 0.5F,
					"Fixture: the use should have ended behind the counter's back");
			twin.tick();
			helper.assertTrue(partial(twin, 0.5F) == 0.5F, "A use the server ended left its fraction behind");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientAttackCooldownKeepsPace(GameTestHelper helper) {
		float[] rates = { 0.25F, 0.25F, 0.25F, 0.25F, 2.0F, 2.0F, MIN, MIN, 1.0F, 1.0F, 0.3F, 0.3F, 4.0F, 1.0F };
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			ServerPlayer server = bodies.server;
			Twin twin = bodies.twin;
			for (Player body : List.of(server, twin)) {
				// An axe swings once a second: twenty ticks of cooldown to count through.
				body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_AXE));
			}
			bodies.setRate(rates[0]);
			for (int warmUp = 0; warmUp < 2; warmUp++) {
				bodies.tickServer();
				bodies.deliver(bodies.drain());
				twin.tick();
			}
			float delay = server.getCurrentItemAttackStrengthDelay();
			helper.assertTrue(delay == 20.0F && twin.getCurrentItemAttackStrengthDelay() == delay,
					"Fixture: the axes' cooldown is " + delay + " and " + twin.getCurrentItemAttackStrengthDelay());
			server.resetAttackStrengthTicker();
			twin.resetAttackStrengthTicker();

			float shown = 0.0F;
			for (int tick = 0; tick < rates.length; tick++) {
				float rate = rates[tick];
				bodies.setRate(rate);
				bodies.tickServer();
				bodies.deliver(bodies.drain());
				twin.tick();
				float indicator = twin.getAttackStrengthScale(0.0F);
				helper.assertTrue(indicator == server.getAttackStrengthScale(0.0F)
						&& twin.getAttackStrengthScale(1.0F) == server.getAttackStrengthScale(1.0F),
						"The client's cooldown reads " + indicator + " in tick " + tick + ", the server's "
								+ server.getAttackStrengthScale(0.0F));
				// The crosshair indicator reads the scale at 0: each tick adds the rate, once, over the cooldown.
				helper.assertTrue(Math.abs(indicator - shown - rate / delay) < 1.0E-5, "The indicator went from " + shown
						+ " to " + indicator + " in tick " + tick + " at rate " + rate);
				shown = indicator;
			}

			twin.resetAttackStrengthTicker();
			helper.assertTrue(twin.getAttackStrengthScale(0.0F) == 0.0F, "A swing left a fraction of the cooldown behind");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientCracksABlockAsFarAsTheServer(GameTestHelper helper) {
		// The client adds its block's progress each tick and stops at 1; the server breaks the block at a stop from
		// 0.7 on. Stopped at the tick the client's count passes 0.7 the block must break, a tick earlier it must not:
		// the two counts are then never a tick apart, through any change of rate.
		float[][] schedules = {
				{ 1.0F },
				{ 4.0F },
				// Not a quarter: 63 quarter ticks of this pickaxe on stone come to 0.7 exactly.
				{ 0.5F },
				{ 4.0F, 4.0F, 0.5F, 0.5F, 0.5F, 0.5F, 2.0F },
				{ 0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 8.0F, MIN, MIN, MIN, MIN, 1.0F },
		};
		for (float[] schedule : schedules) {
			int breaking = crack(helper, schedule, 0);
			helper.assertTrue(breaking >= 0, "The server refused the stop of a block the client had cracked to 0.7 at "
					+ java.util.Arrays.toString(schedule));
			if (breaking > 0) {
				helper.assertTrue(crack(helper, schedule, 1) < 0, "The server broke a block a tick before the client had"
						+ " cracked it to 0.7 at " + java.util.Arrays.toString(schedule));
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientBreakPausePassesAtTheRate(GameTestHelper helper) {
		// The five ticks a client waits between two blocks are its own count: the server knows nothing of them.
		helper.assertTrue(TimeFlowPlaybackSimulation.breakPauseTicks(5, 1.0F) == 5
				&& TimeFlowPlaybackSimulation.breakPauseTicks(5, 4.0F) == 2
				&& TimeFlowPlaybackSimulation.breakPauseTicks(5, 8.0F) == 1
				&& TimeFlowPlaybackSimulation.breakPauseTicks(5, 0.25F) == 20
				&& TimeFlowPlaybackSimulation.breakPauseTicks(5, MIN) == 200,
				"The pause between two blocks does not pass at the rate: " + TimeFlowPlaybackSimulation.breakPauseTicks(5, 4.0F)
						+ " ticks at 4, " + TimeFlowPlaybackSimulation.breakPauseTicks(5, 8.0F) + " at 8, "
						+ TimeFlowPlaybackSimulation.breakPauseTicks(5, 0.25F) + " at a quarter");
		String fault = TimeFlowPlaybackSimulation.breakPauseFault();
		helper.assertTrue(fault == null, String.valueOf(fault));
		// A tick that takes nothing off leaves the pause to vanilla's step as it was; the last step is vanilla's.
		helper.assertTrue(TimeFlowProgress.pauseBeforeVanillaStep(5, 0) == 6 && TimeFlowProgress.pauseBeforeVanillaStep(5, 1) == 5
				&& TimeFlowProgress.pauseBeforeVanillaStep(5, 4) == 2 && TimeFlowProgress.pauseBeforeVanillaStep(2, 8) == 1,
				"The pause handed to vanilla's step is wrong");
		helper.succeed();
	}

	/**
	 * Cracks a stone block with a wooden pickaxe, the rate of each tick from the schedule (its last rate for the rest),
	 * and stops this many ticks before the client's count reaches 0.7. Returns the client ticks counted when the stop
	 * broke the block, or -1 when the block stood.
	 */
	private static int crack(GameTestHelper helper, float[] schedule, int early) {
		try (Arena arena = new Arena(helper); TimeFlowSyncedBodies bodies = on(helper, arena)) {
			ServerPlayer server = bodies.server;
			Twin twin = bodies.twin;
			arena.set(0, 1, 1, Blocks.STONE.defaultBlockState());
			BlockPos target = arena.origin().offset(0, 1, 1);
			BlockState stone = bodies.level.getBlockState(target);
			for (Player body : List.of(server, twin)) {
				body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_PICKAXE));
				body.setOnGround(true);
			}

			// The ticks the client's count needs, with the rate it will have in each.
			int needed = 0;
			float count = 0.0F;
			float plain = stone.getDestroyProgress(twin, bodies.level, target);
			helper.assertTrue(plain > 0.01F && plain < 0.1F, "Fixture: a tick cracks stone by " + plain);
			while (count < 0.7F) {
				count += plain * schedule[Math.min(needed, schedule.length - 1)];
				needed++;
			}
			int stopAfter = needed - early;

			float progress = 0.0F;
			for (int tick = 0; tick < stopAfter; tick++) {
				float rate = schedule[Math.min(tick, schedule.length - 1)];
				bodies.setRate(rate);
				if (tick == 0) {
					// The rate reaches both before the first swing, which the client counts in the tick it starts.
					server.gameMode.tick();
					bodies.deliver(bodies.drain());
					act(server, Action.START_DESTROY_BLOCK, target, 1);
				}
				else {
					bodies.tickServer();
					bodies.deliver(bodies.drain());
				}
				float step = stone.getDestroyProgress(twin, bodies.level, target);
				helper.assertTrue(Math.abs(step - plain * rate) < 1.0E-6, "A tick at " + rate + " cracked the block by "
						+ step + " on the client, not " + plain * rate);
				progress += step;
				helper.assertTrue(bodies.level.getBlockState(target).is(Blocks.STONE), "The block broke before the stop");
			}
			act(server, Action.STOP_DESTROY_BLOCK, target, 2);
			boolean broken = bodies.level.getBlockState(target).isAir();
			if (!broken) {
				act(server, Action.ABORT_DESTROY_BLOCK, target, 3);
			}
			helper.assertTrue(early > 0 || progress >= 0.7F, "Fixture: the client's count stopped at " + progress);
			return broken ? stopAfter : -1;
		}
	}

	private static void act(ServerPlayer player, Action action, BlockPos pos, int sequence) {
		player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, pos, Direction.NORTH, sequence));
	}

	private static TimeFlowSyncedBodies on(GameTestHelper helper, Arena arena) {
		arena.floor();
		TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start());
		bodies.server.setOnGround(true);
		bodies.twin.setOnGround(true);
		return bodies;
	}

	private static float partial(Twin twin, float partialTick) {
		return ((TimeFlowItemUse) (Object) twin).jojo_ripples$itemUsePartialTick(partialTick);
	}

	// What vanilla's first-person bow draws: the use ticks done, less the one of this tick, plus the partial tick.
	private static double drawnAt(Twin twin, float partialTick) {
		return TimeFlowProgress.drawnUseTicks(twin.getTicksUsingItem(), partial(twin, partialTick));
	}

	private static AttributeModifier fieldModifier(double amount) {
		return new AttributeModifier(JojoMod.resLoc("time_flow"), amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static boolean sends(List<Packet<?>> packets, Holder<Attribute> attribute) {
		return packets.stream().filter(ClientboundUpdateAttributesPacket.class::isInstance)
				.map(ClientboundUpdateAttributesPacket.class::cast).flatMap(packet -> packet.getValues().stream())
				.anyMatch(snapshot -> snapshot.attribute().equals(attribute));
	}

	/** The amount of the field's modifier these packets carry for the attribute, null when they carry none. */
	private static Double carried(List<Packet<?>> packets, Holder<Attribute> attribute) {
		return packets.stream().filter(ClientboundUpdateAttributesPacket.class::isInstance)
				.map(ClientboundUpdateAttributesPacket.class::cast).flatMap(packet -> packet.getValues().stream())
				.filter(snapshot -> snapshot.attribute().equals(attribute))
				.flatMap(snapshot -> snapshot.modifiers().stream())
				.filter(modifier -> modifier.id().equals(JojoMod.resLoc("time_flow")))
				.map(AttributeModifier::amount).reduce((first, second) -> second).orElse(null);
	}

	private static boolean carries(List<Packet<?>> packets, Holder<Attribute> attribute, double multiplier) {
		Double amount = carried(packets, attribute);
		return amount != null && amount == multiplier - 1.0;
	}
}
