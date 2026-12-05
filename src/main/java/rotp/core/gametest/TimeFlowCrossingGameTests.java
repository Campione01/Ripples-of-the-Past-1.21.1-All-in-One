package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Snowball;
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
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowCatchUp;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.time.TimeFlowSlowEntry;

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
}
