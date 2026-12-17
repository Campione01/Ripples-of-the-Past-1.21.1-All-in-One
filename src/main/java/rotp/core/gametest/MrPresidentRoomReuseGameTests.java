package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import rotp.core.core.JojoMod;
import rotp.core.init.ModBlocks;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.mrpresident.MrPresidentRoomStateOwner.RoomRecord;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Gold Experience copy's room retires and its section goes to the next room the allocator makes: whatever the retirement
 * leaves of the old room (at most its unbreakable exit gems), the next room is the template's as new, and each of its gems
 * leads out of it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentRoomReuseGameTests {
	private MrPresidentRoomReuseGameTests() {}

	// a batch of its own: the fixture holds the server's room state while the server tick retires the room
	@GameTest(template = "empty", timeoutTicks = 400, batch = "mr_president_room_reuse")
	public static void aRetiredRoomsSectionGoesToTheNextRoomAsNew(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Pig first = pig(helper, 1, 1);
		Pig firstGuest = pig(helper, 3, 1);
		Pig next = pig(helper, 1, 3);
		Pig nextGuest = pig(helper, 3, 3);
		List<UUID> pigs = List.of(first.getUUID(), firstGuest.getUUID(), next.getUUID(), nextGuest.getUUID());
		// the retired room's drops come back to its owner
		AABB returns = new AABB(first.blockPosition()).inflate(8.0D);
		var fixture = MrPresidentRoomFixture.firstFree(helper, first.getUUID(), firstGuest.getUUID()).retiring();
		Runnable cleanUp = () -> {
			for (ServerLevel level : server.getAllLevels()) {
				pigs.forEach(id -> {
					Entity pig = level.getEntity(id);
					if (pig != null) pig.discard();
				});
			}
			helper.getLevel().getEntitiesOfClass(ItemEntity.class, returns).forEach(Entity::discard);
			fixture.close();
		};
		helper.testInfo.addListener(new GameTestListener() {
			private void clean() {
				try {
					cleanUp.run();
				}
				catch (GameTestAssertException failed) {
					// the test has failed already; the fixture gave the server its rooms back before it found this
				}
			}
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { clean(); }
		});
		MrPresidentRoomStateOwner rooms = fixture.rooms;
		ServerLevel roomLevel = fixture.level;
		BlockPos corner = fixture.corner;
		rooms.rememberOwnerPosition(first);
		helper.assertTrue(rooms.enterTargets(helper.getLevel(), first.getUUID(), List.of(firstGuest)), "Setup: the first room was refused");
		helper.assertTrue(corner.equals(section(rooms.getForTurtle(first.getUUID()))),
				"Setup: the first room is not in the allocator's first free section");
		Map<BlockPos, BlockState> asNew = blocks(roomLevel, corner);
		Map<BlockPos, BlockState> gems = gems(asNew);
		int templateGems = roomLevel.getStructureManager().get(MrPresidentRoomStateOwner.ROOM_TEMPLATE).orElseThrow()
				.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), ModBlocks.MR_PRESIDENT_EXIT.get()).size();
		helper.assertTrue(templateGems > 0 && gems.size() == templateGems,
				"Setup: the first room has " + gems.size() + " exit gems, the template " + templateGems);
		// a guest's build, which the retirement takes down
		roomLevel.setBlockAndUpdate(corner.offset(4, 5, 4), Blocks.GLASS.defaultBlockState());
		rooms.retireLifeformCopyRoom(server, first.getUUID());
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(rooms.getForTurtle(first.getUUID()) == null, "The copy's room did not retire"))
				.thenExecute(() -> {
					// at most the unbreakable gems may stay, each where and as the template has it
					Map<BlockPos, BlockState> left = blocks(roomLevel, corner);
					left.forEach((pos, state) -> helper.assertTrue(state.equals(gems.get(pos)),
							"The retired room left " + state + " at " + pos));
					BlockPos gem = gems.keySet().iterator().next();
					helper.assertTrue(rooms.findRoomByBlockPos(gem) == null, "A retired room's gem still leads out of a room");

					rooms.rememberOwnerPosition(next);
					helper.assertTrue(rooms.enterTargets(helper.getLevel(), next.getUUID(), List.of(nextGuest)), "The next room was refused");
					BlockPos reused = section(rooms.getForTurtle(next.getUUID()));
					helper.assertTrue(corner.equals(reused), "The next room did not get the freed section but " + reused);
					Map<BlockPos, BlockState> made = blocks(roomLevel, corner);
					BlockState air = Blocks.AIR.defaultBlockState();
					for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
						BlockState now = made.getOrDefault(pos, air);
						BlockState fresh = asNew.getOrDefault(pos, air);
						helper.assertTrue(now == fresh, "The next room has " + now + " at " + pos + " where a new room has " + fresh);
					}
					gems.keySet().forEach(exit -> {
						RoomRecord leads = rooms.findRoomByBlockPos(exit);
						helper.assertTrue(leads != null && next.getUUID().equals(leads.turtleUuid()),
								"The gem at " + exit + " leads out of " + leads + ", not the next room");
					});
					helper.assertTrue(roomLevel.getEntity(nextGuest.getUUID()) instanceof Pig guest
							&& rooms.isInRoom(server, next.getUUID(), guest), "The next room's guest is not in it");
					cleanUp.run();
				})
				.thenSucceed();
	}

	private static Pig pig(GameTestHelper helper, int x, int z) {
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(x, 2, z));
		pig.setNoGravity(true);
		return pig;
	}

	private static BlockPos section(RoomRecord room) {
		return room == null || room.roomSectionX() == null ? null
				: new BlockPos(room.roomSectionX() << 4, room.roomSectionY() << 4, room.roomSectionZ() << 4);
	}

	private static Map<BlockPos, BlockState> blocks(ServerLevel level, BlockPos corner) {
		Map<BlockPos, BlockState> found = new LinkedHashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir()) found.put(pos.immutable(), state);
		}
		return found;
	}

	private static Map<BlockPos, BlockState> gems(Map<BlockPos, BlockState> blocks) {
		Map<BlockPos, BlockState> gems = new LinkedHashMap<>();
		blocks.forEach((pos, state) -> {
			if (state.is(ModBlocks.MR_PRESIDENT_EXIT.get())) gems.put(pos, state);
		});
		return gems;
	}
}
