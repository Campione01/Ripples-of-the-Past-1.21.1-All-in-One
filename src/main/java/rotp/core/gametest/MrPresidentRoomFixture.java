package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.AABB;
import rotp.core.core.JojoMod;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.mrpresident.MrPresidentRoomStateOwner.RoomRecord;
import rotp.core.world.dimension.ModDimensions;

final class MrPresidentRoomFixture implements AutoCloseable {
	private static final String FILE = JojoMod.MOD_ID + "-mr_president_room_state";
	final ServerLevel level;
	final BlockPos corner;
	final MrPresidentRoomStateOwner rooms;
	private final GameTestHelper helper;
	private final GameTestChunkTickets tickets;
	private final DimensionDataStorage storage;
	private final MrPresidentRoomStateOwner original;
	private final UUID owner;
	private final UUID roomId;
	private final UUID guest;
	private final CompoundTag before;
	private boolean retires;
	private boolean roomLetGo;
	private boolean closed;

	static MrPresidentRoomFixture reserved(GameTestHelper helper, UUID owner, UUID guest, int slot) {
		int x = -32 - slot;
		ListTag records = new ListTag();
		records.add(reservation(owner, x, 14, -32).toNbt());
		return new MrPresidentRoomFixture(helper, roomLevel(helper), new BlockPos(x << 4, 224, -512), records, owner, guest);
	}

	/**
	 * The owner gets no section of his own: the allocator gives the first room it makes the section (0, 14, 0), clear of
	 * the ground at y 224, for the sections below it are reserved in memory. Freed, it goes to the next room it makes.
	 */
	static MrPresidentRoomFixture firstFree(GameTestHelper helper, UUID owner, UUID guest) {
		ListTag records = new ListTag();
		for (int y = 0; y < 14; y++) records.add(reservation(UUID.randomUUID(), 0, y, 0).toNbt());
		return new MrPresidentRoomFixture(helper, roomLevel(helper), new BlockPos(0, 224, 0), records, owner, guest);
	}

	private static ServerLevel roomLevel(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		ServerLevel level = server.getLevel(ModDimensions.MR_PRESIDENT);
		if (level == null) level = server.getLevel(Level.NETHER);
		helper.assertTrue(level != null && level != helper.getLevel(), "A second dimension is required for the room");
		return level;
	}

	static MrPresidentRoomFixture missing(GameTestHelper helper, UUID owner, UUID guest) {
		ServerLevel level = helper.getLevel();
		helper.assertTrue(level.getServer().getLevel(ModDimensions.MR_PRESIDENT) == null,
				"The missing-dimension test needs an absent room dimension");
		// Reserve the allocator's first sections in memory. Even the old fallback can only build in the checked air.
		ListTag records = new ListTag();
		for (int y = 0; y < 16; y++) {
			records.add(reservation(UUID.randomUUID(), 0, y, 0).toNbt());
			records.add(reservation(UUID.randomUUID(), 0, y, 1).toNbt());
			if (y < 14) records.add(reservation(UUID.randomUUID(), -1, y, 0).toNbt());
		}
		return new MrPresidentRoomFixture(helper, level, new BlockPos(-16, 224, 0), records, owner, guest);
	}

	private static RoomRecord reservation(UUID owner, int x, int y, int z) {
		return new RoomRecord(owner, UUID.randomUUID(), false, null, x, y, z, null, List.of(),
				null, null, null, null, null, null, null, null);
	}

	private MrPresidentRoomFixture(GameTestHelper helper, ServerLevel level, BlockPos corner, ListTag records,
			UUID owner, UUID guest) {
		this.helper = helper;
		this.level = level;
		this.corner = corner;
		this.owner = owner;
		this.guest = guest;
		tickets = new GameTestChunkTickets(helper, level).holdChunk(new ChunkPos(corner));
		assertEmpty();
		CompoundTag saved = new CompoundTag();
		saved.put("Rooms", records);
		rooms = level == helper.getLevel() ? MrPresidentRoomStateOwner.load(saved, level.registryAccess())
				: loadIn(level, saved);
		roomId = rooms.getOrCreateForTurtle(owner).roomId();
		original = MrPresidentRoomStateOwner.get(level.getServer());
		before = original.save(new CompoundTag(), level.registryAccess());
		helper.assertTrue(original.getForTurtle(owner) == null, "Room fixture owner is already in use");
		ServerLevel dedicated = level.getServer().getLevel(ModDimensions.MR_PRESIDENT);
		storage = (dedicated != null ? dedicated : level.getServer().overworld()).getDataStorage();
		storage.set(FILE, rooms);
	}

	// Scope the alternate dimension to this test's state, never the server's dimension map.
	private static MrPresidentRoomStateOwner loadIn(ServerLevel level, CompoundTag saved) {
		try {
			var load = MrPresidentRoomStateOwner.class.getDeclaredMethod("loadRooms", CompoundTag.class, ResourceKey.class);
			load.setAccessible(true);
			return (MrPresidentRoomStateOwner) load.invoke(null, saved, level.dimension());
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not load the isolated room", error);
		}
	}

	/** From here on nobody but the product holds the room's chunk; the fixture takes it again to clear it. */
	void letGoOfRoom() {
		roomLetGo = true;
		tickets.release();
	}

	static void stopRoomWork(MrPresidentRoomStateOwner rooms) {
		try {
			var stop = MrPresidentRoomStateOwner.class.getDeclaredMethod("stopRoomWork");
			stop.setAccessible(true);
			stop.invoke(rooms);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not stop work on the isolated room", error);
		}
	}

	/**
	 * For a test that ends by retiring the room: the reservation is then gone, and what a retirement keeps (the
	 * unbreakable exit gems) is still cleared from the fixture's own section, with the drops it left there and below.
	 */
	MrPresidentRoomFixture retiring() {
		retires = true;
		return this;
	}

	// A retirement drops what guests built and returns the drops it finds in the room once: the rest fall below.
	private void discardDrops() {
		AABB fall = new AABB(corner.getX() - 8, level.getMinBuildHeight(), corner.getZ() - 8,
				corner.getX() + 24, corner.getY() + 24, corner.getZ() + 24);
		level.getEntitiesOfClass(ItemEntity.class, fall).forEach(Entity::discard);
	}

	void assertEmpty() {
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
			helper.assertTrue(level.getBlockState(pos).is(Blocks.AIR) && level.getBlockEntity(pos) == null,
					"Room fixture found a block or block entity at " + pos + ": " + level.getBlockState(pos));
		}
		List<Entity> inside = level.getEntitiesOfClass(Entity.class, new AABB(corner).expandTowards(15, 15, 15));
		helper.assertTrue(inside.isEmpty(), "Room fixture found an entity in its section: " + inside);
	}

	void clearBlocks() {
		RoomRecord record = rooms.getForTurtle(owner);
		if (record != null || !retires) {
			helper.assertTrue(record != null && roomId.equals(record.roomId()) && owner.equals(record.turtleUuid()),
					"Room fixture lost its reservation");
			if (record.roomSectionX() == null) return;
			helper.assertTrue(corner.equals(new BlockPos(record.roomSectionX() << 4, record.roomSectionY() << 4,
					record.roomSectionZ() << 4)), "Room fixture moved outside its reservation");
		}
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
			if (level.getBlockEntity(pos) instanceof Container container) container.clearContent();
			if (!level.getBlockState(pos).isAir()) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
						| Block.UPDATE_SUPPRESS_DROPS);
			}
		}
	}

	@Override
	public void close() {
		if (closed) return;
		closed = true;
		try {
			if (roomLetGo) tickets.holdChunk(new ChunkPos(corner));
			for (ServerLevel world : level.getServer().getAllLevels()) {
				Entity victim = world.getEntity(guest);
				if (victim != null) victim.discard();
			}
			if (retires) discardDrops();
			clearBlocks();
			assertEmpty();
		}
		finally {
			storage.set(FILE, original);
			tickets.release();
			stopRoomWork(rooms);
		}
		helper.assertTrue(MrPresidentRoomStateOwner.get(level.getServer()) == original
				&& before.equals(original.save(new CompoundTag(), level.registryAccess())), "Room fixture leaked its saved state");
	}
}
