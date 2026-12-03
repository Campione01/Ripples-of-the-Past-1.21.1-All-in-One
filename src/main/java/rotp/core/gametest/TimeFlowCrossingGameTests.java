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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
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
import rotp.core.subsystems.time.TimeFlowEntitySync;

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
