package rotp.core.mrpresident;

import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentCopyRoomGameTests {
	private MrPresidentCopyRoomGameTests() {}

	@GameTest(template = "empty")
	public static void coldCopyRoomRetiresOutsideTheArrivalCallback(GameTestHelper helper) {
		var roomLevel = helper.getLevel();
		var server = roomLevel.getServer();
		var roomChunk = new ChunkPos(8192, 8192);
		var owner = UUID.randomUUID();
		var record = new MrPresidentRoomStateOwner.RoomRecord(owner, UUID.randomUUID(), true,
				roomLevel.dimension().location().toString(), roomChunk.x, 12, roomChunk.z,
				null, List.of(), null, null, null, null, null, null, null, null);
		ListTag serializedRooms = new ListTag();
		serializedRooms.add(record.toNbt());
		CompoundTag saved = new CompoundTag();
		saved.put("Rooms", serializedRooms);
		var rooms = MrPresidentRoomStateOwner.load(saved, roomLevel.registryAccess());

		helper.assertTrue(roomLevel.getChunkSource().getChunkNow(roomChunk.x, roomChunk.z) == null,
				"The test room must start unloaded");
		rooms.retireLifeformCopyRoom(server, owner);
		helper.assertTrue(roomLevel.getChunkSource().getChunkNow(roomChunk.x, roomChunk.z) == null
						&& rooms.getForTurtle(owner) != null,
				"Retiring a copy's room loaded the chunk inside the caller");

		var reload = MrPresidentRoomStateOwner.load(rooms.save(new CompoundTag(), roomLevel.registryAccess()),
				roomLevel.registryAccess());
		reload.tickCopyRoomRetirements(server);
		helper.assertTrue(reload.getForTurtle(owner) == null, "The queued room was not retired after reload");
		helper.succeed();
	}
}
