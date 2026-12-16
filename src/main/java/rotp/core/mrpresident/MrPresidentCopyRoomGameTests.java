package rotp.core.mrpresident;

import java.util.List;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentCopyRoomGameTests {
	private MrPresidentCopyRoomGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 600, batch = "mr_president_cold_room")
	public static void coldCopyRoomRetiresOutsideTheArrivalCallback(GameTestHelper helper) {
		var roomLevel = helper.getLevel();
		var server = roomLevel.getServer();
		var roomChunk = new ChunkPos(8192, 8192);
		var roomChunks = legacyFootprint(roomChunk);
		Vec3 exit = helper.absoluteVec(new Vec3(0.5D, 3.0D, 0.5D));
		var owner = UUID.randomUUID();
		var rooms = coldRoom(roomLevel, owner, roomChunk, exit);

		helper.assertTrue(roomChunks.stream().noneMatch(chunk -> loaded(roomLevel, chunk)),
				"The test room must start unloaded");
		rooms.retireLifeformCopyRoom(server, owner);
		helper.assertTrue(roomChunks.stream().noneMatch(chunk -> loaded(roomLevel, chunk) || holdsWorkTicket(roomLevel, chunk))
				&& rooms.getForTurtle(owner) != null,
				"Retiring a copy's room loaded the chunk inside the caller");

		var reload = MrPresidentRoomStateOwner.load(rooms.save(new CompoundTag(), roomLevel.registryAccess()),
				roomLevel.registryAccess());
		releaseWhenFinished(helper, reload);
		long started = System.nanoTime();
		reload.tickRoomWork(server, 0);
		helper.assertTrue(roomChunks.stream().noneMatch(chunk -> loaded(roomLevel, chunk))
				&& reload.getForTurtle(owner) != null, "The first cleanup tick synchronously loaded a cold room or retired it early in "
						+ (System.nanoTime() - started) / 1_000_000L + " ms");
		helper.assertTrue(roomChunks.stream().allMatch(chunk -> holdsWorkTicket(roomLevel, chunk))
				&& !holdsWorkTicket(roomLevel, new ChunkPos(roomChunk.x + 1, roomChunk.z + 1)),
				"Cleanup must ticket the whole legacy room and leave the next chunk unticketed");
		assertExpiredWorkReleasesTickets(helper, exit);

		// GameTestServer runs unpaced. Pump the product's tickets only after proving the caller and
		// first tick were nonblocking. Passing false prevents getChunk from adding its own ticket.
		var cache = roomLevel.getChunkSource();
		cache.pollTask();
		for (ChunkPos chunk : roomChunks) {
			helper.assertTrue(cache.getChunk(chunk.x, chunk.z, ChunkStatus.FULL, false) != null,
					"Room ticket did not supply terrain for " + chunk);
		}
		// Terrain arrived at the old deadline, but no entity inbox has been processed yet.
		long deadline = MrPresidentRoomStateOwner.ROOM_WORK_WAIT_TICKS;
		helper.assertTrue(roomChunks.stream().noneMatch(chunk -> roomLevel.areEntitiesLoaded(chunk.toLong())),
				"Expected terrain before entities");
		reload.tickRoomWork(server, deadline);
		helper.assertTrue(roomChunks.stream().allMatch(chunk -> holdsWorkTicket(roomLevel, chunk))
				&& reload.getForTurtle(owner) != null, "Loading progress must keep the room ticketed while entities arrive");

		var entities = ((ServerLevelHistoryAccessor) roomLevel).jojo_ripples$entityManager();
		server.managedBlock(() -> {
			cache.pollTask();
			entities.tick();
			return roomChunks.stream().allMatch(chunk -> roomLevel.areEntitiesLoaded(chunk.toLong()));
		});

		int x = roomChunk.getMinBlockX();
		int z = roomChunk.getMinBlockZ();
		// The first two x columns are the first cleanup slice. A premature advance would skip this block.
		List<BlockPos> blocks = List.of(new BlockPos(x - 7, 199, z - 1), new BlockPos(x, 199, z - 1),
				new BlockPos(x - 1, 199, z), new BlockPos(x, 199, z));
		long[] workTick = { deadline + 1 };
		helper.startSequence()
				.thenExecute(() -> {
					blocks.forEach(pos -> roomLevel.setBlockAndUpdate(pos, Blocks.DIAMOND_BLOCK.defaultBlockState()));
					reload.tickRoomWork(server, workTick[0]++);
					helper.assertTrue(roomLevel.getBlockState(blocks.getFirst()).isAir(),
							"Cleanup skipped the first slice while entities were pending");
					helper.assertTrue(reload.getForTurtle(owner) != null
							&& blocks.stream().anyMatch(pos -> roomLevel.getBlockState(pos).is(Blocks.DIAMOND_BLOCK)),
							"One cleanup tick consumed all the block work");
				})
				.thenWaitUntil(() -> {
					reload.tickRoomWork(server, workTick[0]++);
					helper.assertTrue(reload.getForTurtle(owner) == null, "Waiting for the queued room to retire");
				})
				.thenExecute(() -> {
					helper.assertTrue(roomChunks.stream().noneMatch(chunk -> holdsWorkTicket(roomLevel, chunk))
							&& !holdsWorkTicket(roomLevel, new ChunkPos(BlockPos.containing(exit))),
							"Completed cleanup left a room or return ticket");
					helper.assertTrue(blocks.stream().allMatch(pos -> {
						var chunk = roomLevel.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
						return chunk != null && chunk.getBlockState(pos).isAir();
					}), "The cleanup did not clear all four room chunks");
					List<ItemEntity> drops = roomLevel.getEntitiesOfClass(ItemEntity.class,
							new AABB(exit, exit).inflate(2.0D), item -> item.getItem().is(Items.DIAMOND_BLOCK));
					helper.assertTrue(drops.stream().mapToInt(item -> item.getItem().getCount()).sum() == blocks.size(),
							"The room's blocks did not return once each");
					drops.forEach(ItemEntity::discard);
				})
				.thenSucceed();
	}

	private static void assertExpiredWorkReleasesTickets(GameTestHelper helper, Vec3 exit) {
		ServerLevel level = helper.getLevel();
		var center = new ChunkPos(8224, 8224);
		var chunks = legacyFootprint(center);
		UUID owner = UUID.randomUUID();
		var rooms = coldRoom(level, owner, center, exit);
		releaseWhenFinished(helper, rooms);
		rooms.retireLifeformCopyRoom(level.getServer(), owner);
		rooms.tickRoomWork(level.getServer(), 0);
		helper.assertTrue(chunks.stream().allMatch(chunk -> holdsWorkTicket(level, chunk)), "No tickets to test on timeout");
		// Let the deadline pass without polling or committing any chunk tasks.
		rooms.tickRoomWork(level.getServer(), MrPresidentRoomStateOwner.ROOM_WORK_WAIT_TICKS);
		helper.assertTrue(chunks.stream().noneMatch(chunk -> holdsWorkTicket(level, chunk))
				&& rooms.getForTurtle(owner) != null, "Timeout must release tickets and retain the queued room");
		rooms.tickRoomWork(level.getServer(), 2L * MrPresidentRoomStateOwner.ROOM_WORK_WAIT_TICKS);
		helper.assertTrue(chunks.stream().allMatch(chunk -> holdsWorkTicket(level, chunk)), "The room must be able to retry");
		rooms.stopRoomWork();
		helper.assertTrue(chunks.stream().noneMatch(chunk -> holdsWorkTicket(level, chunk)), "Stopping must release tickets");
	}

	private static List<ChunkPos> legacyFootprint(ChunkPos center) {
		return List.of(new ChunkPos(center.x - 1, center.z - 1), new ChunkPos(center.x, center.z - 1),
				new ChunkPos(center.x - 1, center.z), center);
	}

	private static MrPresidentRoomStateOwner coldRoom(ServerLevel level, UUID owner, ChunkPos center, Vec3 exit) {
		String levelId = level.dimension().location().toString();
		var record = new MrPresidentRoomStateOwner.RoomRecord(owner, new UUID(0x8000L + center.x, 0x8000L + center.z),
				true, levelId, null, null, null, null, List.of(), null, null, null, null, levelId, exit.x, exit.y, exit.z);
		ListTag serialized = new ListTag();
		serialized.add(record.toNbt());
		CompoundTag saved = new CompoundTag();
		saved.put("Rooms", serialized);
		return MrPresidentRoomStateOwner.load(saved, level.registryAccess());
	}

	private static boolean loaded(ServerLevel level, ChunkPos chunk) {
		return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
	}

	private static boolean holdsWorkTicket(ServerLevel level, ChunkPos chunk) {
		try {
			var manager = ServerChunkCache.class.getDeclaredField("distanceManager");
			manager.setAccessible(true);
			var tickets = DistanceManager.class.getDeclaredField("tickets");
			tickets.setAccessible(true);
			Object entries = ((Long2ObjectMap<?>) tickets.get(manager.get(level.getChunkSource()))).get(chunk.toLong());
			if (entries instanceof Iterable<?> active) {
				for (Object entry : active) {
					if (entry instanceof Ticket<?> ticket && ticket.getType() == MrPresidentRoomStateOwner.ROOM_WORK_TICKET) return true;
				}
			}
			return false;
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not read room tickets", error);
		}
	}

	private static void releaseWhenFinished(GameTestHelper helper, MrPresidentRoomStateOwner rooms) {
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { rooms.stopRoomWork(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { rooms.stopRoomWork(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
				rooms.stopRoomWork();
			}
		});
	}
}
