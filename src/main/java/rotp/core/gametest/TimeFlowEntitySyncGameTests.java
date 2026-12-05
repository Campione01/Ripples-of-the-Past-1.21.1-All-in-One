package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Driver;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Scene;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Wire;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;

/**
 * A client takes an entity's ticks at the rate the server tells it, so that what it simulates itself stays where the
 * server has it. Here: the server tells that rate when it changes and to each client that comes to track the entity,
 * the rate it tells is the rate the level really ticks the entity at, and the clock a client keeps for it takes the
 * server's steps and draws the entity through each of them.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowEntitySyncGameTests {
	private static final String BATCH = "time_flow_entity_sync";

	private TimeFlowEntitySyncGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowEntityRateIsToldToItsClients(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos floor = helper.absolutePos(new BlockPos(1, 24, 1));
		try (Scene scene = new Scene(helper); Driver late = new Driver(level); Wire wire = new Wire()) {
			for (int x = -1; x <= 6; x++) {
				scene.set(floor.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
			}
			ItemEntity item = scene.add(item(level, floor, 0));
			ItemEntity born = scene.add(item(level, floor, 1));
			ArmorStand slowed = scene.spawn(EntityType.ARMOR_STAND, above(floor, 2));
			ArmorStand plain = scene.spawn(EntityType.ARMOR_STAND, above(floor, 4));
			Boat boat = scene.spawn(EntityType.BOAT, above(floor, 6));
			for (Entity entity : List.of(item, slowed, plain, boat)) {
				level.tickNonPassenger(entity);
			}
			helper.assertTrue(wire.sent.isEmpty() && Float.isNaN(TimeFlowEntitySync.toldRate(item)),
					"An entity at no rate was told of to its clients: " + wire.sent);

			UUID field = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_entity_sync"),
					TimeFlowFields.Scope.dimension(level.dimension()), 0.25F,
					entity -> entity == item || entity == born || entity == slowed || entity == boat || entity == late.player));
			try {
				// A new client hears the rate before the entity's first tick in the field has told the others.
				NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, item));
				helper.assertTrue(wire.sent.size() == 1 && wire.toPlayer == late.player && isRate(wire.sent.getFirst(), item, 0.25F)
						&& Float.isNaN(TimeFlowEntitySync.toldRate(item)),
						"A client that came to track a slowed item was not told its rate: " + wire.sent);
				helper.assertTrue(!((TrTimeFlowEntityPacket) wire.sent.getFirst()).fresh(),
						"An item that has ticked was told of as new: " + wire.sent);
				wire.sent.clear();
				wire.toPlayer = null;
				// One the server has not ticked yet is new to its clients: they wait for its first position.
				NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, born));
				helper.assertTrue(wire.sent.size() == 1 && isRate(wire.sent.getFirst(), born, 0.25F)
						&& ((TrTimeFlowEntityPacket) wire.sent.getFirst()).fresh(),
						"An item the server has not ticked yet was not told of as new: " + wire.sent);
				wire.sent.clear();
				wire.toPlayer = null;

				item.hasImpulse = false;
				slowed.hasImpulse = false;
				plain.hasImpulse = false;
				level.tickNonPassenger(item);
				level.tickNonPassenger(slowed);
				level.tickNonPassenger(plain);
				helper.assertTrue(wire.sent.size() == 2 && isRate(wire.sent.get(0), item, 0.25F)
						&& isRate(wire.sent.get(1), slowed, 0.25F) && wire.toPlayer == null
						&& TimeFlowEntitySync.toldRate(item) == 0.25F && Float.isNaN(TimeFlowEntitySync.toldRate(plain)),
						"The slowed item and the slowed armor stand were not told of, each once, or another was: " + wire.sent);
				// With its rate the tracker sends where each is: its own next turn may be a second off.
				helper.assertTrue(item.hasImpulse && slowed.hasImpulse && !plain.hasImpulse,
						"An entity whose rate was told was not marked for the tracker to place afresh, or a plain one was");

				// A boat in a field keeps its own ticks and moves by the field's steps: the vehicle sync tells of it.
				wire.sent.clear();
				level.tickNonPassenger(boat);
				helper.assertTrue(wire.sent.stream().noneMatch(TrTimeFlowEntityPacket.class::isInstance)
						&& TimeFlowEntitySync.rateFor(boat) == 1.0F && TimeFlowEntitySync.rateFor(late.player) == 1.0F,
						"A field boat or a player was given a rate for whole ticks: " + wire.sent);

				wire.sent.clear();
				item.hasImpulse = false;
				slowed.hasImpulse = false;
				level.tickNonPassenger(item);
				level.tickNonPassenger(slowed);
				helper.assertTrue(wire.sent.isEmpty(), "An unchanged rate was told again: " + wire.sent);
				// An item at rest marks itself on every fourth tick of its own; the armor stand never does.
				helper.assertTrue(!slowed.hasImpulse, "An entity at an unchanged rate was placed afresh");

				TimeFlowFields.update(level.getServer(), field, new TimeFlowFields.Field(JojoMod.resLoc("gametest_entity_sync"),
						TimeFlowFields.Scope.dimension(level.dimension()), 4.0F,
						entity -> entity == item || entity == slowed || entity == plain));
				level.tickNonPassenger(item);
				helper.assertTrue(wire.sent.size() == 1 && isRate(wire.sent.getFirst(), item, 4.0F)
						&& TimeFlowEntitySync.toldRate(item) == 4.0F, "A changed rate was not told: " + wire.sent);

				// With a rider it ticks once a tick, carrying the rider: its clients are told it keeps to no rate now.
				wire.sent.clear();
				level.tickNonPassenger(slowed);
				helper.assertTrue(wire.sent.size() == 1 && isRate(wire.sent.getFirst(), slowed, 4.0F),
						"Fixture: the armor stand should be told of at the new rate: " + wire.sent);
				wire.sent.clear();
				helper.assertTrue(plain.startRiding(slowed, true), "Fixture: could not seat the rider");
				slowed.hasImpulse = false;
				level.tickNonPassenger(slowed);
				helper.assertTrue(wire.sent.size() == 1 && isReleased(wire.sent.getFirst(), slowed)
						&& Float.isNaN(TimeFlowEntitySync.toldRate(slowed)) && TimeFlowEntitySync.rateFor(slowed) == 1.0F,
						"An entity that took a rider on was not released: " + wire.sent);
				helper.assertTrue(slowed.hasImpulse, "A released entity was not placed afresh");
				NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, plain));
				helper.assertTrue(wire.sent.size() == 1 && TimeFlowEntitySync.rateFor(plain) == 1.0F,
						"A new client was told a rate for a rider, which ticks with what it rides: " + wire.sent);
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}

			wire.sent.clear();
			level.tickNonPassenger(item);
			helper.assertTrue(wire.sent.size() == 1 && isReleased(wire.sent.getFirst(), item)
					&& Float.isNaN(TimeFlowEntitySync.toldRate(item)), "Leaving the field did not release the item: " + wire.sent);
			wire.sent.clear();
			NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, item));
			level.tickNonPassenger(item);
			helper.assertTrue(wire.sent.isEmpty(), "A plain item was told of: " + wire.sent);

			// An entity that leaves the level at a rate is forgotten with it.
			UUID again = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_entity_sync"),
					TimeFlowFields.Scope.dimension(level.dimension()), 0.5F, entity -> entity == item));
			try {
				level.tickNonPassenger(item);
				helper.assertTrue(TimeFlowEntitySync.toldRate(item) == 0.5F, "Fixture: the item is not in the field");
				item.discard();
				helper.assertTrue(Float.isNaN(TimeFlowEntitySync.toldRate(item)), "A removed item stayed told of");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), again);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowEntityRateToldIsTheRateItTicksAt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos floor = helper.absolutePos(new BlockPos(1, 28, 1));
		Scene scene = new Scene(helper);
		List<UUID> fields = new ArrayList<>();
		// The level itself ticks these for two seconds: each with the rate its clients must hear of.
		Map<Entity, Float> rates = new LinkedHashMap<>();
		Map<Entity, Integer> ticked = new LinkedHashMap<>();
		try {
			for (int x = -1; x <= 16; x++) {
				scene.set(floor.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
			}
			int place = 0;
			for (float rate : new float[] { 0.25F, 0.3F, 4.0F, 2.5F }) {
				rates.put(scene.add(item(level, floor, place++)), rate);
				rates.put(scene.spawn(EntityType.ARMOR_STAND, above(floor, place++)), rate);
				PrimedTnt tnt = scene.spawn(EntityType.TNT, above(floor, place++));
				tnt.setFuse(20000);
				rates.put(tnt, rate);
			}
			// These keep to no rate of whole ticks: a cart in a field moves by the field's steps within its own tick.
			Minecart cart = scene.spawn(EntityType.MINECART, above(floor, place++));
			rates.put(cart, 4.0F);
			ItemEntity outside = scene.add(item(level, floor, place));
			for (float rate : new float[] { 0.25F, 0.3F, 4.0F, 2.5F }) {
				List<Entity> members = rates.entrySet().stream().filter(entry -> entry.getValue() == rate)
						.map(Map.Entry::getKey).toList();
				fields.add(TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_entity_rate"),
						TimeFlowFields.Scope.dimension(level.dimension()), rate, members::contains)));
			}
			rates.put(outside, 1.0F);
			rates.keySet().forEach(entity -> ticked.put(entity, entity.tickCount));
		}
		catch (RuntimeException | Error failure) {
			fields.forEach(field -> TimeFlowFields.remove(level.getServer(), field));
			scene.close();
			throw failure;
		}
		long start = level.getGameTime();
		int span = 40;
		helper.runAfterDelay(span, () -> {
			try {
				helper.assertTrue(level.getGameTime() == start + span, "Fixture: " + (level.getGameTime() - start)
						+ " game ticks passed, not " + span);
				for (Map.Entry<Entity, Float> entry : rates.entrySet()) {
					Entity entity = entry.getKey();
					boolean keepsItsTicks = entity instanceof Minecart || entry.getValue() == 1.0F;
					float told = TimeFlowEntitySync.rateFor(entity);
					helper.assertTrue(!entity.isRemoved(), "Fixture: " + entity + " is gone");
					helper.assertTrue(told == (keepsItsTicks ? 1.0F : entry.getValue()), "The clients of " + entity
							+ " in a field at " + entry.getValue() + " are told the rate " + told);
					helper.assertTrue(keepsItsTicks ? Float.isNaN(TimeFlowEntitySync.toldRate(entity))
							: TimeFlowEntitySync.toldRate(entity) == told, "The clients of " + entity
									+ " were last told " + TimeFlowEntitySync.toldRate(entity) + ", not " + told);
					// The steps of the game times since: what a client's clock counts from the rate it was told.
					int due = 0;
					for (long time = start + 1; time <= start + span; time++) {
						due += LevelTickRateState.stepsAt(time, told, 1);
					}
					int taken = entity.tickCount - ticked.get(entity);
					helper.assertTrue(taken == due, "The level ticked " + entity + " " + taken + " times in " + span
							+ " game ticks; at the rate " + told + " its clients are told, they tick it " + due + " times");
				}
			}
			finally {
				fields.forEach(field -> TimeFlowFields.remove(level.getServer(), field));
				scene.close();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowEntityClockTakesTheServersStepsAndDrawsThemThrough(GameTestHelper helper) {
		for (float rate : new float[] { TimeFlowFields.MIN_RATE, 0.2F, 0.25F, 0.3F, 0.7F, 1.0F, 1.5F, 4.0F, 64.0F, 100.0F }) {
			for (long time = 0; time < 300; time++) {
				helper.assertTrue(TimeFlowEntityClock.stepsAt(time, rate) == LevelTickRateState.stepsAt(time, rate, 1)
						&& TimeFlowPlaybackSimulation.stepsAt(time, rate) == LevelTickRateState.stepsAt(time, rate, 1),
						"A client steps differently from the server at rate " + rate + ", game time " + time);
			}
		}
		helper.assertTrue(TimeFlowEntityClock.ticksUntilStep(3, 0.25F) == 1 && TimeFlowEntityClock.ticksUntilStep(4, 0.25F) == 4
				&& TimeFlowEntityClock.ticksUntilStep(5, 0.25F) == 3 && TimeFlowEntityClock.ticksUntilStep(77, 4.0F) == 1
				&& TimeFlowEntityClock.ticksUntilStep(0, TimeFlowFields.MIN_RATE) == 40
				&& TimeFlowEntityClock.ticksUntilStep(9, Float.NaN) == 1, "The ticks until an entity's next step are wrong");

		// A quarter rate: the step of game time 3 is drawn over the four ticks until that of game time 7.
		TimeFlowEntityClock clock = new TimeFlowEntityClock(0.25F, 3, 100, 0.0F);
		helper.assertTrue(clock.rate() == 0.25F && clock.steps(3, 101) == 1 && clock.steps(3, 102) == 0, "The step of a tick was not taken once");
		clock.stepped(3, 101);
		helper.assertTrue(clock.partialTick(101, 0.0F) == 0.0F && clock.partialTick(101, 0.5F) == 0.125F
				&& clock.partialTick(103, 0.0F) == 0.5F && clock.partialTick(104, 0.5F) == 0.875F
				&& clock.partialTick(105, 0.0F) == 1.0F && clock.partialTick(109, 0.5F) == 1.0F,
				"The frames of a quarter-rate step are not drawn over its four ticks");
		helper.assertTrue(clock.steps(4, 103) == 0 && clock.steps(5, 104) == 0 && clock.steps(6, 105) == 0 && clock.steps(7, 106) == 1,
				"The next quarter-rate step did not come four ticks on");
		// At rate 1 and above the frame's own partial tick stands.
		TimeFlowEntityClock quick = new TimeFlowEntityClock(4.0F, 50, 7, 0.0F);
		helper.assertTrue(quick.steps(50, 8) == 4, "A fourfold tick did not take four steps");
		quick.stepped(50, 8);
		helper.assertTrue(quick.partialTick(8, 0.37F) == 0.37F && quick.partialTick(9, 0.2F) == 1.0F,
				"The frames of a fourfold tick are not the client's own");

		String fault = TimeFlowPlaybackSimulation.entityClockFault();
		helper.assertTrue(fault == null, String.valueOf(fault));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowEntityRatePacketSurvivesTheWire(GameTestHelper helper) {
		for (TrTimeFlowEntityPacket packet : List.of(TrTimeFlowEntityPacket.paced(7, TimeFlowFields.MIN_RATE),
				TrTimeFlowEntityPacket.paced(1 << 21, 64.0F), TrTimeFlowEntityPacket.paced(9, 4.0F, true),
				TrTimeFlowEntityPacket.paced(10, 0.0F),
				TrTimeFlowEntityPacket.released(12))) {
			RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
			try {
				TrTimeFlowEntityPacket.Handler.STREAM_CODEC.encode(wire, packet);
				TrTimeFlowEntityPacket read = TrTimeFlowEntityPacket.Handler.STREAM_CODEC.decode(wire);
				helper.assertTrue(read.entityId() == packet.entityId() && wire.readableBytes() == 0
						&& Float.floatToIntBits(read.rate()) == Float.floatToIntBits(packet.rate()) && read.fresh() == packet.fresh(),
						"The wire changed " + packet + " into " + read);
			}
			finally {
				wire.release();
			}
		}
		helper.assertTrue(TrTimeFlowEntityPacket.paced(1, 0.01F).isPaced() && TrTimeFlowEntityPacket.paced(1, 4.0F).isPaced()
				&& !TrTimeFlowEntityPacket.released(1).isPaced() && !TrTimeFlowEntityPacket.paced(1, 1.0F).isPaced()
				&& TrTimeFlowEntityPacket.paced(1, 0.0F).isPaced() && !TrTimeFlowEntityPacket.paced(1, -2.0F).isPaced()
				&& !TrTimeFlowEntityPacket.paced(1, Float.POSITIVE_INFINITY).isPaced(),
				"A rate nothing can keep to was taken for one");
		helper.succeed();
	}

	private static boolean isRate(CustomPacketPayload sent, Entity entity, float rate) {
		return sent instanceof TrTimeFlowEntityPacket packet && packet.entityId() == entity.getId() && packet.rate() == rate
				&& packet.isPaced();
	}

	private static boolean isReleased(CustomPacketPayload sent, Entity entity) {
		return sent instanceof TrTimeFlowEntityPacket packet && packet.entityId() == entity.getId() && !packet.isPaced();
	}

	private static Vec3 above(BlockPos floor, int place) {
		return Vec3.atBottomCenterOf(floor.offset(place, 1, 0));
	}

	private static ItemEntity item(ServerLevel level, BlockPos floor, int place) {
		Vec3 at = above(floor, place);
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STONE), 0.0, 0.0, 0.0);
		item.setUnlimitedLifetime();
		return item;
	}
}
