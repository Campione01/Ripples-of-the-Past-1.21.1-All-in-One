package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowCatchUp;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.time.TimeFlowSlowEntry;
import rotp.core.subsystems.time.TimeFlowVehicleSync;

/**
 * What a client moves by its own ticks stays where the server has it when the server's side of a field changes under
 * it: the entity crosses the field's edge in the middle of a tick, or the server stalls and catches up.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowCrossingGameTests {
	private TimeFlowCrossingGameTests() {}

	@GameTest(template = "empty", batch = "time_flow_crossing")
	public static void timeFlowItemLeavingAFieldMidTickTakesTheStepsItsClientsTake(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos base = helper.absolutePos(new BlockPos(1, 4, 1));
		ChunkPos chunk = new ChunkPos(base);
		// 0.6 inside the east edge of the field's chunk, flying east: it is out in the second of its four steps.
		double edge = chunk.getMaxBlockX() + 1.0D;
		ItemEntity item = new ItemEntity(level, edge - 0.6D, base.getY() + 0.5D, chunk.getMiddleBlockZ() + 0.5D,
				new ItemStack(Items.GOLD_INGOT), 0.45D, 0.0D, 0.0D);
		item.setNoGravity(true);
		item.setUnlimitedLifetime();
		UUID field = TimeFlowFields.add(level.getServer(), new Field(JojoMod.resLoc("gametest_crossing"),
				Scope.area(level.dimension(), chunk, 0), 4.0F, entity -> entity == item));
		try {
			long time = level.getGameTime();
			int before = item.tickCount;
			level.tickNonPassenger(item);
			float told = TimeFlowEntitySync.toldRate(item);
			int taken = item.tickCount - before;
			helper.assertTrue(told == 4.0F && !item.chunkPosition().equals(chunk),
					"Fixture: the item did not leave the fourfold field in one tick: told " + told + ", at " + item.position());
			// A client takes the steps of the rate it was told for the whole tick (ClientEntityTimeFlow.endTick).
			int clients = LevelTickRateState.stepsAt(time, told, 1);
			helper.assertTrue(taken == clients, "In the tick it left the field the server stepped the item " + taken
					+ " times, its clients " + clients + " times: they draw it ahead of the server and pull it back");
			before = item.tickCount;
			level.tickNonPassenger(item);
			helper.assertTrue(Float.isNaN(TimeFlowEntitySync.toldRate(item)) && item.tickCount - before == 1,
					"Out of the field the item was not released to one step a tick");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_flow_crossing")
	public static void timeFlowQuarterEntryDoesNotReverseItemOrSnowball(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
		Vec3 outside = new Vec3(chunk.getMiddleBlockX() + 0.5D, helper.absolutePos(BlockPos.ZERO).getY() + 5.0D,
				chunk.getMaxBlockZ() + 1.1D);
		int wait = 4 - Math.floorMod(level.getGameTime(), 4);
		helper.runAfterDelay(wait, () -> {
			assertQuarterEntry(helper, chunk,
					new ItemEntity(level, outside.x, outside.y, outside.z, new ItemStack(Items.GOLD_INGOT)),
					new ItemEntity(level, outside.x, outside.y, outside.z, new ItemStack(Items.GOLD_INGOT)),
					new Vec3(0.0D, -0.15D, -0.32D));
			assertQuarterEntry(helper, chunk,
					new Snowball(level, outside.x, outside.y, outside.z), new Snowball(level, outside.x, outside.y, outside.z),
					new Vec3(0.0D, 0.35D, -0.466D));
			helper.succeed();
		});
	}

	private static void assertQuarterEntry(GameTestHelper helper, ChunkPos chunk, Entity server, Entity client, Vec3 motion) {
		ServerLevel level = helper.getLevel();
		long time = level.getGameTime();
		helper.assertTrue(TimeFlowEntityClock.stepsAt(time, 0.25F) == 0, "Fixture: the crossing tick must have no quarter-rate step");
		server.setDeltaMovement(motion);
		client.setDeltaMovement(motion);
		List<Packet<?>> wire = new ArrayList<>();
		ServerEntity tracker = new ServerEntity(level, server, 20, true, wire::add);
		VecDeltaCodec codec = client.getPositionCodec();
		codec.setBase(server.position());
		UUID field = TimeFlowFields.add(level.getServer(), new Field(JojoMod.resLoc("gametest_slow_entry"),
				Scope.area(level.dimension(), chunk, 0), 0.25F, entity -> entity == server));
		try {
			tracker.sendChanges();
			wire.clear();
			level.tickNonPassenger(server);
			helper.assertTrue(server.chunkPosition().equals(chunk), "Fixture: the server never entered the test field");

			// The client ran its ordinary step into the field and another step before hearing the new rate.
			client.tick();
			client.setOldPosAndRot();
			client.tick();
			Vec3 predicted = client.position();
			helper.assertTrue(predicted.z < server.getZ() - 0.3D, "Fixture: the client must be one physical step ahead");

			int previousTicks = server.tickCount;
			level.tickNonPassenger(server);
			helper.assertTrue(TimeFlowEntitySync.toldRate(server) == 0.25F && server.tickCount == previousTicks
					&& server.hasImpulse && wire.isEmpty(), "Fixture: the rate must precede the forced tracking position");
			TimeFlowEntityClock clock = new TimeFlowEntityClock(0.25F, time + 1, 100, 0.0F);
			TimeFlowSlowEntry entry = new TimeFlowSlowEntry(client, clock, 100);
			helper.assertTrue(clock.steps(time + 1, 101) == 0, "The client stepped while awaiting the delayed tracker");

			tracker.sendChanges();
			for (Packet<?> packet : wire) {
				if (packet instanceof ClientboundSetEntityMotionPacket speed) {
					client.lerpMotion(speed.getXa(), speed.getYa(), speed.getZa());
				}
			}
			ClientboundMoveEntityPacket move = wire.stream().filter(ClientboundMoveEntityPacket.class::isInstance)
					.map(ClientboundMoveEntityPacket.class::cast).filter(ClientboundMoveEntityPacket::hasPosition)
					.findFirst().orElseThrow(() -> new AssertionError("Fixture: the tracker did not send a relative position"));
			Vec3 tracked = codec.decode(move.getXa(), move.getYa(), move.getZa());
			codec.setBase(tracked);
			if (!entry.keepPrediction(client, tracked.x, tracked.y, tracked.z, move.isOnGround(), 101)) {
				client.lerpTo(tracked.x, tracked.y, tracked.z, client.getYRot(), client.getXRot(), 3);
			}
			clock.placed();
			helper.assertTrue(client.position().equals(predicted), "Quarter-rate entry rewound " + server.getType()
					+ " by " + (client.getZ() - predicted.z) + " blocks");
			helper.assertTrue(codec.decode(0, 0, 0).equals(tracked) && tracked.distanceToSqr(server.position()) < 1.0E-7D,
					"The position codec must follow the server while the client keeps the step");
			helper.assertTrue(clock.steps(time + 3, 103) == 0 && clock.steps(time + 7, 107) == 1,
					"The predicted step must be counted once before ordinary quarter-rate ticking resumes");

			Vec3 correction = tracked.add(0.0D, 0.05D, 0.0D);
			helper.assertTrue(!entry.keepPrediction(client, correction.x, correction.y, correction.z, move.isOnGround(), 102),
					"A different authoritative position must still be applied during the handoff");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
			server.discard();
			client.discard();
		}
	}

	/**
	 * A client moves a projectile or an item by its own ticks and hears a tick late that the server slows it to a quarter,
	 * so it has taken a step the server has not. What the tracker then sends is the step before: a relative move off by
	 * the millimetres its motion, cut off at 1/8000, has drifted, or the whole position from a flight of more than eight
	 * blocks. Neither may pull the client back, and the client takes the server's next step as the one it took ahead.
	 * The clients here do with the packets of a real tracker what the packet handlers and ClientEntityTimeFlow do.
	 */
	@GameTest(template = "empty", batch = "time_flow_quarter_entry", timeoutTicks = 200)
	public static void timeFlowQuarterEntryNeverPullsATrackedFlightBack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		ChunkPos chunk = new ChunkPos(origin);
		Set<Entity> members = Collections.newSetFromMap(new IdentityHashMap<>());
		List<Flight> flights = new ArrayList<>();
		for (Plan plan : PLANS) {
			for (Order order : Order.values()) {
				// Four launches a tick apart meet the four phases of the quarter rate.
				for (int launch = 0; launch < 4; launch++) {
					flights.add(new Flight(plan, order, launch, level, plan.start(chunk, origin.getY() + 40.5D)));
				}
			}
		}
		FlightWire network = new FlightWire();
		UUID field = TimeFlowFields.add(level.getServer(), new Field(JojoMod.resLoc("gametest_quarter_entry"),
				Scope.area(level.dimension(), chunk, 0), 0.25F, members::contains));
		int[] ticks = { 0 };
		boolean[] over = { false };
		Runnable close = () -> {
			over[0] = true;
			network.close();
			TimeFlowFields.remove(level.getServer(), field);
			flights.forEach(Flight::discard);
		};
		helper.onEachTick(() -> {
			if (over[0]) {
				return;
			}
			try {
				for (Flight flight : flights) {
					if (flight.launch == ticks[0]) {
						flight.begin(members, network);
					}
					flight.advance(level.getGameTime());
				}
				ticks[0]++;
			}
			catch (RuntimeException | Error failure) {
				close.run();
				throw failure;
			}
		});
		helper.runAfterDelay(45, () -> {
			over[0] = true;
			try {
				List<String> fixtures = new ArrayList<>();
				List<String> pulled = new ArrayList<>();
				List<String> astray = new ArrayList<>();
				for (Flight flight : flights) {
					flight.report(fixtures, pulled, astray);
				}
				helper.assertTrue(fixtures.isEmpty(), "Fixture: " + fixtures.size() + " of " + flights.size()
						+ " flights are not what they should be: " + firstOf(fixtures, 6));
				helper.assertTrue(pulled.isEmpty(), "Entering the quarter-rate field pulled the client back in " + pulled.size()
						+ " of " + flights.size() + " tracked flights: " + firstOf(pulled, 8));
				helper.assertTrue(astray.isEmpty(), "At the first server step after the rate the client was not where the server was in "
						+ astray.size() + " of " + flights.size() + " tracked flights: " + firstOf(astray, 8));
			}
			finally {
				close.run();
			}
			helper.succeed();
		});
	}

	/** The first flight of each kind in the lines, up to the count: each line starts with the name of its kind. */
	private static String firstOf(List<String> lines, int count) {
		List<String> shown = new ArrayList<>();
		Set<String> kinds = new HashSet<>();
		for (String line : lines) {
			if (shown.size() < count && kinds.add(line.substring(0, line.indexOf('/')))) {
				shown.add(line);
			}
		}
		return String.join("; ", shown);
	}

	/**
	 * The server stalls for 1.2 seconds, then runs the ticks it missed back to back. Its clients went on moving the
	 * slowed item meanwhile: what the tracker would send of it while the server catches up is behind them.
	 */
	@GameTest(template = "empty", batch = "time_flow_stall", timeoutTicks = 200)
	public static void timeFlowServerCatchingUpSendsNoPlaceBehindItsClients(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 3, 0)));
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.GOLD_INGOT), 0.0D, 0.06D, 0.0D);
		item.setNoGravity(true);
		item.setUnlimitedLifetime();
		item.setNeverPickUp();
		helper.assertTrue(level.addFreshEntity(item), "Fixture: could not add the item");
		UUID field = TimeFlowFields.add(server, new Field(JojoMod.resLoc("gametest_stall"),
				Scope.dimension(level.dimension()), 0.25F, entity -> entity == item));
		// Per tick: how late it ran, the place packets the item's tracker sent, the item's ticks so far.
		List<long[]> rows = new ArrayList<>();
		int[] places = { 0 };
		ServerEntity[] tracker = { null };
		helper.onEachTick(() -> {
			if (tracker[0] == null) {
				// Started a few ticks in, so that its turn every twenty ticks does not fall on the end of the catch-up.
				if (helper.getTick() < 5) {
					return;
				}
				tracker[0] = new ServerEntity(level, item, 20, true, packet -> places[0] += isPlace(packet) ? 1 : 0);
			}
			places[0] = 0;
			tracker[0].sendChanges();
			long perTick = server.tickRateManager().nanosecondsPerTick();
			rows.add(new long[] { Util.getNanos() - (server.getNextTickTime() - perTick), places[0], item.tickCount });
		});
		helper.runAfterDelay(20, () -> {
			try {
				Thread.sleep(1200L);
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			// A GameTest server runs its ticks as fast as it can. One that plays keeps to a tick in 50 ms and is now
			// as far behind as it slept: it runs the ticks it missed back to back, as this one does anyway.
			behind(server, 1150L * 1_000_000L);
		});
		helper.runAfterDelay(100, () -> {
			try {
				long perTick = server.tickRateManager().nanosecondsPerTick();
				int stall = 0;
				while (stall < rows.size() && rows.get(stall)[0] < 10L * perTick) {
					stall++;
				}
				helper.assertTrue(stall > 0 && stall < rows.size(), "Fixture: the server did not fall behind after its stall: "
						+ rows.stream().map(row -> row[0] / 1_000_000L + "ms").toList());
				int end = stall;
				while (end < rows.size() && rows.get(end)[0] >= 2L * perTick) {
					end++;
				}
				helper.assertTrue(end - stall >= 8 && end < rows.size(),
						"Fixture: the server caught up with " + (end - stall) + " ticks two or more late");
				helper.assertTrue(rows.get(end - 1)[2] - rows.get(stall - 1)[2] >= 2,
						"Fixture: the item did not step while the server caught up");
				long behind = 0;
				for (int i = stall; i < end; i++) {
					behind += rows.get(i)[1];
				}
				helper.assertTrue(behind == 0, "While the server caught up after a stall its tracker sent " + behind
						+ " places of the slowed item, each behind where its clients had moved it already");
				int onTime = end;
				long released = 0;
				while (onTime < rows.size() && rows.get(onTime)[0] >= perTick / 4) {
					released += rows.get(onTime)[1];
					onTime++;
				}
				helper.assertTrue(onTime < rows.size(), "Fixture: the server was not on time again");
				released += rows.get(onTime)[1];
				helper.assertTrue(released > 0, "Once the server was on time again the item's place was not sent at once");
			}
			finally {
				TimeFlowFields.remove(server, field);
				item.discard();
			}
			helper.succeed();
		});
	}

	/**
	 * The server stalls for 3.5 seconds less than fifteen seconds after it last gave ticks up, so it gives up none and
	 * runs all seventy it missed back to back. Its clients went on meanwhile: until it is on time again, the slowed item's
	 * place and the level's time it would send are behind them.
	 */
	@GameTest(template = "empty", batch = "time_flow_long_stall", timeoutTicks = 300)
	public static void timeFlowServerCatchingUpFromALongStallHoldsBackUntilOnTime(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 3, 0)));
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.GOLD_INGOT), 0.0D, 0.06D, 0.0D);
		item.setNoGravity(true);
		item.setUnlimitedLifetime();
		item.setNeverPickUp();
		helper.assertTrue(level.addFreshEntity(item), "Fixture: could not add the item");
		UUID field = TimeFlowFields.add(server, new Field(JojoMod.resLoc("gametest_long_stall"),
				Scope.dimension(level.dimension()), 0.25F, entity -> entity == item));
		// Per tick: how late it ran, the place packets the item's tracker sent, 1 if the server held the item's place
		// and the level's time back, the test's tick.
		List<long[]> rows = new ArrayList<>();
		int[] places = { 0 };
		ServerEntity[] tracker = { null };
		long[] stalledIn = { Long.MAX_VALUE };
		helper.onEachTick(() -> {
			if (tracker[0] == null) {
				if (helper.getTick() < 5) {
					return;
				}
				tracker[0] = new ServerEntity(level, item, 20, true, packet -> places[0] += isPlace(packet) ? 1 : 0);
			}
			places[0] = 0;
			tracker[0].sendChanges();
			long perTick = server.tickRateManager().nanosecondsPerTick();
			rows.add(new long[] { Util.getNanos() - (server.getNextTickTime() - perTick), places[0],
					TimeFlowCatchUp.holdsPlace(item) ? 1 : 0, helper.getTick() });
		});
		helper.runAfterDelay(20, () -> {
			try {
				Thread.sleep(300L);
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
			behind(server, 3500L * 1_000_000L);
			gaveUpTicksJustNow(server);
			stalledIn[0] = helper.getTick();
		});
		helper.runAfterDelay(160, () -> {
			try {
				long perTick = server.tickRateManager().nanosecondsPerTick();
				// The catch-up begins with the tick after the stall: the stalled tick began on time, whichever of this
				// test's two tasks of that tick ran first.
				int stall = 0;
				while (stall < rows.size() && rows.get(stall)[3] <= stalledIn[0]) {
					stall++;
				}
				helper.assertTrue(stall < rows.size() && rows.get(stall)[0] >= 60L * perTick,
						"Fixture: the server was not 3.5 seconds behind after its stall: "
								+ rows.stream().map(row -> row[0] / 1_000_000L + "ms").toList());
				int end = stall;
				while (end < rows.size() && 2L * rows.get(end)[0] >= perTick) {
					end++;
				}
				helper.assertTrue(end < rows.size(), "Fixture: the server was not on time again");
				int letGo = 0;
				long sentBehind = 0;
				long mostBehind = 0;
				for (int i = stall; i < end; i++) {
					long[] row = rows.get(i);
					if (row[0] >= perTick && row[2] == 0) {
						letGo++;
						sentBehind += row[1];
						mostBehind = Math.max(mostBehind, row[0] / perTick);
					}
				}
				helper.assertTrue(letGo == 0, "While the server caught up from a long stall it stopped holding back "
						+ mostBehind + " ticks behind its clients: for " + letGo + " ticks the level's time and the slowed"
						+ " item's place could go out behind them, setting their clock back and pulling the item back ("
						+ sentBehind + " places sent)");
				helper.assertTrue(rows.get(end)[2] == 0, "Once the server was on time again it still held back the"
						+ " slowed item's place and the level's time");
			}
			finally {
				TimeFlowFields.remove(server, field);
				item.discard();
			}
			helper.succeed();
		});
	}

	// MinecraftServer#runServer gives ticks up at most once in fifteen seconds: as if it had a moment ago.
	private static void gaveUpTicksJustNow(MinecraftServer server) {
		try {
			java.lang.reflect.Field last = MinecraftServer.class.getDeclaredField("lastOverloadWarningNanos");
			last.setAccessible(true);
			last.setLong(server, server.getNextTickTime());
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not set when the server last gave ticks up", error);
		}
	}

	// MinecraftServer#runServer: the time the next tick is due at.
	private static void behind(MinecraftServer server, long nanos) {
		try {
			java.lang.reflect.Field next = MinecraftServer.class.getDeclaredField("nextTickTimeNanos");
			next.setAccessible(true);
			next.setLong(server, Util.getNanos() - nanos);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not set when the next tick is due", error);
		}
	}

	private static boolean isPlace(Packet<?> packet) {
		return packet instanceof ClientboundMoveEntityPacket move && move.hasPosition()
				|| packet instanceof ClientboundTeleportEntityPacket || packet instanceof ClientboundSetEntityMotionPacket;
	}

	// The game ticks a flight runs on after its rate went out.
	private static final int HORIZON = 12;
	// What a position may put a client back by along its flight and still be told from a step.
	private static final double BACK_TOLERANCE = 0.02D;

	private static final List<Plan> PLANS = List.of(
			new Plan("item", TimeFlowCrossingGameTests::ingot, 0.32D, 0.98D, 10, false, false),
			new Plan("slow snowball", TimeFlowCrossingGameTests::snowball, 0.47D, 0.99D, 7, false, false),
			new Plan("egg", TimeFlowCrossingGameTests::egg, 0.6D, 0.99D, 6, false, false),
			new Plan("near snowball", TimeFlowCrossingGameTests::snowball, 1.5D, 0.99D, 3, false, false),
			new Plan("near ender pearl", TimeFlowCrossingGameTests::pearl, 1.5D, 0.99D, 3, false, false),
			new Plan("slow arrow", TimeFlowCrossingGameTests::arrow, 1.2D, 0.99D, 4, false, false),
			new Plan("exact slow snowball", TimeFlowCrossingGameTests::snowball, 0.47D, 0.99D, 4, false, true),
			new Plan("far snowball", TimeFlowCrossingGameTests::snowball, 1.5D, 0.99D, 6, true, false),
			new Plan("far ender pearl", TimeFlowCrossingGameTests::pearl, 1.5D, 0.99D, 7, true, false),
			new Plan("full arrow", TimeFlowCrossingGameTests::arrow, 3.0D, 0.99D, 3, true, false),
			new Plan("far slow arrow", TimeFlowCrossingGameTests::arrow, 1.2D, 0.99D, 8, true, false),
			new Plan("exact far snowball", TimeFlowCrossingGameTests::snowball, 1.5D, 0.99D, 6, true, true),
			new Plan("exact full arrow", TimeFlowCrossingGameTests::arrow, 3.0D, 0.99D, 3, true, true));

	private static Entity ingot(ServerLevel level, Vec3 at) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.GOLD_INGOT));
		item.setUnlimitedLifetime();
		item.setNeverPickUp();
		return item;
	}

	private static Entity snowball(ServerLevel level, Vec3 at) {
		return new Snowball(level, at.x, at.y, at.z);
	}

	private static Entity egg(ServerLevel level, Vec3 at) {
		return new ThrownEgg(level, at.x, at.y, at.z);
	}

	private static Entity pearl(ServerLevel level, Vec3 at) {
		ThrownEnderpearl pearl = new ThrownEnderpearl(EntityType.ENDER_PEARL, level);
		pearl.setPos(at);
		return pearl;
	}

	private static Entity arrow(ServerLevel level, Vec3 at) {
		return new Arrow(level, at.x, at.y, at.z, new ItemStack(Items.ARROW), null);
	}

	private enum Order {
		/** A game tick's client tick comes before the packets its server tick sent. */
		CLIENT_FIRST,
		/** The packets come before the client tick. */
		PACKETS_FIRST,
		/** The rate comes after the client tick, the tracker's position of the next game tick before it. */
		SPLIT
	}

	private interface EntityMaker {
		Entity make(ServerLevel level, Vec3 at);
	}

	/**
	 * A kind of flight into the field's chunk from the next one over. The client takes {@code stepsBefore} steps and the
	 * one after them enters the field. {@code absolute}: the position the tracker sends after the rate is a teleport.
	 * {@code exact}: the motion is one the client's copy has to the last bit, so that it does not drift.
	 */
	private record Plan(String name, EntityMaker maker, double speed, double drag, int stepsBefore, boolean absolute,
			boolean exact) {
		private Vec3 heading() {
			return new Vec3(0.06D, 0.08D, -1.0D).normalize().scale(speed);
		}

		Vec3 start(ChunkPos chunk, double y) {
			double along = Math.abs(heading().z);
			double travel = 0.5D * along * Math.pow(drag, stepsBefore);
			for (int step = 0; step < stepsBefore; step++) {
				travel += along * Math.pow(drag, step);
			}
			return new Vec3(chunk.getMiddleBlockX() + 0.5D, y, chunk.getMaxBlockZ() + 1.0D + travel);
		}

		/** The client's copy is cut off at 1/8000: a motion just short of the next 1/8000 puts it furthest off. */
		Vec3 motion(int launch) {
			double fraction = exact ? 0.01D : 0.6D + 0.1D * launch;
			Vec3 heading = heading();
			return new Vec3(cutOff(heading.x, fraction), cutOff(heading.y, fraction), cutOff(heading.z, fraction));
		}

		private static double cutOff(double value, double fraction) {
			return Math.signum(value) * (Math.floor(Math.abs(value) * 8000.0D) + fraction) / 8000.0D;
		}
	}

	/** What a flight's tracker or its rate sent in one tracker call. */
	private record Sent(int call, Packet<?> packet, TrTimeFlowEntityPacket rate) {}

	/** Takes what the time-flow syncs send of the entities of the flights, and passes on the rest. */
	private static final class FlightWire implements TimeFlowVehicleSync.Transport, AutoCloseable {
		private final TimeFlowVehicleSync.Transport network;
		private final Map<Entity, Flight> flights = new IdentityHashMap<>();
		private boolean closed;

		FlightWire() {
			network = TimeFlowVehicleSync.swapTransport(this);
		}

		@Override
		public void toTrackers(Entity entity, CustomPacketPayload payload) {
			Flight flight = flights.get(entity);
			if (flight != null && payload instanceof TrTimeFlowEntityPacket rate) {
				flight.rateSent(rate);
			}
			else {
				network.toTrackers(entity, payload);
			}
		}

		@Override
		public void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
			network.toPlayer(player, payload);
		}

		@Override
		public void close() {
			if (!closed) {
				closed = true;
				TimeFlowVehicleSync.swapTransport(network);
			}
		}
	}

	/**
	 * An entity the server ticks and tracks into the field, and the client's copy of it, which takes the tracker's packets
	 * and the rate as ClientPacketListener and ClientEntityTimeFlow do, in a tick order the test chooses.
	 */
	private static final class Flight {
		private final Plan plan;
		private final Order order;
		final int launch;
		private final ServerLevel level;
		private final Vec3 at;
		private final List<Sent> queue = new ArrayList<>();
		private Entity server;
		private Entity client;
		private ServerEntity tracker;
		private int interval;
		private long now;
		// The server: its tracker calls, the one under way, the one the rate went out in and the next, which places it
		private int calls;
		private int call;
		private int rateCall = -1;
		private int forcedCall = -1;
		private long rateTime;
		private boolean stepped;
		private boolean steppedWithRate;
		// The client: the time-flow state of the copy, its client tick and the step index of that tick
		private TimeFlowEntityClock clock;
		private TimeFlowSlowEntry entry;
		private long tick;
		private long lastIndex;
		private boolean heard;
		private Vec3 seen;
		private String forced = "none";
		private double worst;
		private String worstAt = "";
		private boolean periodicHeard;
		private boolean checked;
		private boolean auditExempt;
		private double gap;
		private double step;
		private boolean done;
		private String fault;

		Flight(Plan plan, Order order, int launch, ServerLevel level, Vec3 at) {
			this.plan = plan;
			this.order = order;
			this.launch = launch;
			this.level = level;
			this.at = at;
		}

		void begin(Set<Entity> members, FlightWire network) {
			Vec3 motion = plan.motion(launch);
			server = plan.maker().make(level, at);
			server.setDeltaMovement(motion);
			client = plan.maker().make(level, at);
			ClientboundSetEntityMotionPacket told = new ClientboundSetEntityMotionPacket(server.getId(), motion);
			client.lerpMotion(told.getXa(), told.getYa(), told.getZa());
			client.syncPacketPositionCodec(at.x, at.y, at.z);
			interval = server.getType().updateInterval();
			tracker = new ServerEntity(level, server, interval, server.getType().trackDeltas(),
					packet -> queue.add(new Sent(call, packet, null)));
			// Its first call sends the place the client was spawned at.
			tracker.sendChanges();
			queue.clear();
			calls = 1;
			members.add(server);
			network.flights.put(server, this);
		}

		void rateSent(TrTimeFlowEntityPacket packet) {
			queue.add(new Sent(call, null, packet));
			if (rateCall < 0 && packet.isPaced()) {
				rateCall = call;
				forcedCall = call + 1;
				rateTime = now;
			}
		}

		void advance(long time) {
			if (server == null || done) {
				return;
			}
			now = time;
			try {
				call = calls++;
				tracker.sendChanges();
				int ticked = server.tickCount;
				level.tickNonPassenger(server);
				stepped = server.tickCount > ticked;
				if (call == rateCall) {
					steppedWithRate = stepped;
				}
				if (order == Order.PACKETS_FIRST || order == Order.SPLIT && call == forcedCall) {
					deliver();
					clientTick();
				}
				else {
					clientTick();
					deliver();
				}
				audit();
				done = rateCall >= 0 && now - rateTime >= HORIZON || calls > 60;
			}
			catch (RuntimeException | AssertionError error) {
				fault = String.valueOf(error);
				done = true;
			}
		}

		private void clientTick() {
			tick++;
			lastIndex = now;
			if (clock != null) {
				if (clock.steps(now, tick) <= 0) {
					return;
				}
				clock.stepped(now, tick);
			}
			client.setOldPosAndRot();
			client.tickCount++;
			client.tick();
			observe("its own step", false);
		}

		private void deliver() {
			for (Sent sent : queue) {
				if (sent.rate() != null) {
					hear(sent.rate());
				}
				else if (sent.packet() instanceof ClientboundSetEntityMotionPacket speed) {
					client.lerpMotion(speed.getXa(), speed.getYa(), speed.getZa());
				}
				else if (sent.packet() instanceof ClientboundMoveEntityPacket move) {
					relative(move, sent.call());
				}
				else if (sent.packet() instanceof ClientboundTeleportEntityPacket teleport) {
					absolute(teleport, sent.call());
				}
			}
			queue.clear();
		}

		/** ClientEntityTimeFlow.onRate. */
		private void hear(TrTimeFlowEntityPacket packet) {
			if (!packet.isPaced()) {
				clock = null;
				entry = null;
				return;
			}
			if (clock != null && clock.rate() == packet.rate()) {
				return;
			}
			boolean slowingFromNormal = clock == null && !packet.fresh() && packet.rate() < 1.0F;
			if (clock == null) {
				clock = new TimeFlowEntityClock(packet.rate(), lastIndex + 1, tick, 0.0F);
			}
			else {
				clock.retime(packet.rate(), lastIndex + 1, tick, 0.0F);
			}
			entry = slowingFromNormal && !client.isPassenger() && !client.isVehicle()
					&& TimeFlowEntitySync.simulatedByClients(client) ? new TimeFlowSlowEntry(client, clock, tick) : null;
			heard = true;
			seen = client.position();
		}

		/** ClientPacketListener.handleMoveEntity with the mixin's placeRelative. */
		private void relative(ClientboundMoveEntityPacket packet, int sentIn) {
			if (packet.hasPosition()) {
				VecDeltaCodec codec = client.getPositionCodec();
				Vec3 to = codec.decode(packet.getXa(), packet.getYa(), packet.getZa());
				codec.setBase(to);
				place(to, packet.isOnGround());
				client.setOnGround(packet.isOnGround());
				if (clock != null) {
					clock.placed();
				}
				if (sentIn == forcedCall && forced.equals("none")) {
					forced = "relative";
				}
				observe("a relative position of tracker call " + sentIn, periodic(sentIn));
			}
			else {
				client.setOnGround(packet.isOnGround());
			}
		}

		/** ClientPacketListener.handleTeleportEntity with the mixin's placeAbsolute. */
		private void absolute(ClientboundTeleportEntityPacket packet, int sentIn) {
			Vec3 to = new Vec3(packet.getX(), packet.getY(), packet.getZ());
			client.syncPacketPositionCodec(to.x, to.y, to.z);
			place(to, packet.isOnGround());
			client.setOnGround(packet.isOnGround());
			if (clock != null) {
				if (entry != null) {
					entry.relocated();
				}
				clock.placed();
			}
			if (sentIn == forcedCall && forced.equals("none")) {
				forced = "absolute";
			}
			observe("a teleport of tracker call " + sentIn, periodic(sentIn));
		}

		private void place(Vec3 to, boolean onGround) {
			boolean kept = clock != null && entry != null && entry.keepPrediction(client, to.x, to.y, to.z, onGround, tick);
			if (kept) {
				client.lerpTo(client.getX(), client.getY(), client.getZ(), client.getYRot(), client.getXRot(), 3);
			}
			else {
				client.lerpTo(to.x, to.y, to.z, client.getYRot(), client.getXRot(), 3);
			}
		}

		/**
		 * A tracker's position on its own cadence reaches a client that is a step ahead of it in vanilla too, whenever the
		 * client ticks first: only what the rate sets going is the crossing's.
		 */
		private boolean periodic(int sentIn) {
			return sentIn != forcedCall && sentIn % interval == 0;
		}

		private void observe(String what, boolean exempt) {
			Vec3 shown = client.position();
			if (heard && exempt) {
				periodicHeard = true;
			}
			if (heard && !exempt) {
				Vec3 heading = server.getDeltaMovement();
				double along = heading.lengthSqr() > 1.0E-8D ? shown.subtract(seen).dot(heading.normalize()) : 0.0D;
				if (along < worst) {
					worst = along;
					worstAt = what + " at R" + (now >= rateTime ? "+" : "") + (now - rateTime);
				}
			}
			seen = shown;
		}

		/** At the server's first step after the rate, and the tracker's position, the client is where the server is. */
		private void audit() {
			if (checked || !heard || forcedCall < 0 || call < forcedCall || !(steppedWithRate || stepped)) {
				return;
			}
			checked = true;
			auditExempt = periodicHeard;
			Vec3 heading = server.getDeltaMovement();
			step = heading.length();
			gap = heading.lengthSqr() > 1.0E-8D ? client.position().subtract(server.position()).dot(heading.normalize()) : 0.0D;
		}

		void report(List<String> fixtures, List<String> pulled, List<String> astray) {
			String id = plan.name() + "/" + order + "/+" + launch + (steppedWithRate ? "/B" : "/A");
			String expected = plan.absolute() ? "absolute" : "relative";
			if (fault != null) {
				fixtures.add(id + " failed with " + fault);
			}
			else if (!heard || entry == null) {
				fixtures.add(id + " was not slowed from normal on its client");
			}
			else if (!forced.equals(expected)) {
				fixtures.add(id + " got " + forced + " as its first position after the rate, not " + expected);
			}
			else if (!done || !checked) {
				fixtures.add(id + " did not get to its first step after the rate");
			}
			else {
				if (worst < -BACK_TOLERANCE) {
					pulled.add(String.format(Locale.ROOT, "%s went back %.3f at %s", id, -worst, worstAt));
				}
				if (!auditExempt && Math.abs(gap) > 0.5D * step) {
					astray.add(String.format(Locale.ROOT, "%s is %.3f from the server (a step is %.3f)", id, gap, step));
				}
			}
		}

		void discard() {
			if (server != null) {
				server.discard();
			}
			if (client != null) {
				client.discard();
			}
		}
	}
}
