package rotp.core.gametest;

import java.lang.reflect.Method;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementBlocks;
import rotp.core.api.world.FinishedChunks;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.target.ActionTarget;

/** Land that is asked for and still being generated: a look at its blocks holds the server up until it is there. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FinishedChunksGameTests {
	private static final TicketType<ChunkPos> ASKED_FOR = TicketType.create(JojoMod.MOD_ID + ":gametest_unfinished",
			(first, second) -> Long.compare(first.toLong(), second.toLong()));

	private FinishedChunksGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void landStillBeingMadeIsNotWaitedFor(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerChunkCache chunks = level.getChunkSource();
		BlockPos here = helper.absolutePos(BlockPos.ZERO);
		ChunkPos land = new ChunkPos(here.offset(-65536, 0, 0));
		BlockPos middle = land.getMiddleBlockPosition(here.getY());
		LivingEntity actor = EntityType.PIG.create(level);
		chunks.addRegionTicket(ASKED_FOR, land, 0, land);
		try {
			Method update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
			update.setAccessible(true);
			update.invoke(chunks);
			helper.assertTrue(level.isLoaded(middle) && chunks.getChunkNow(land.x, land.z) == null,
					"Setup: the land must be asked for and not there yet");
			helper.assertTrue(!FinishedChunks.isReady(level, middle) && !FinishedChunks.isReady(level, land.x, land.z)
					&& !FinishedChunks.isReadyWithNeighbours(level, middle), "Land that is still being made passes for finished");
			int changed = ElementBlocks.apply(level, middle, Element.WATER, actor, 2);
			boolean empty = new ActionTarget(middle, Direction.UP).isEmpty(level);
			helper.assertTrue(changed == 0 && empty && chunks.getChunkNow(land.x, land.z) == null,
					"The server waited for the land: " + changed + " blocks watered, an empty target " + empty);

			level.getChunk(land.x, land.z);
			helper.assertTrue(FinishedChunks.isReady(level, middle) && FinishedChunks.isReadyWithNeighbours(level, middle),
					"Finished land passes for unfinished");
			BlockPos edge = land.getBlockAt(0, here.getY(), 8);
			helper.assertTrue(chunks.getChunkNow(land.x - 1, land.z) == null, "Setup: the land beside it must not be there");
			helper.assertTrue(FinishedChunks.isReady(level, edge) && !FinishedChunks.isReadyWithNeighbours(level, edge),
					"A block on the edge does not ask for the land beside it");
			helper.assertTrue(FinishedChunks.areReady(level, middle, edge) && !FinishedChunks.areReady(level, edge.west(20), middle)
					&& !FinishedChunks.areReady(level, middle, edge.west(20)), "An area goes by one of its corners alone");
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("ServerChunkCache.runDistanceManagerUpdates is not reachable", e);
		}
		finally {
			chunks.removeRegionTicket(ASKED_FOR, land, 0, land);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCollisionQuestionGoesByTheLandBesideIt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerChunkCache chunks = level.getChunkSource();
		BlockPos here = helper.absolutePos(BlockPos.ZERO);
		ChunkPos land = new ChunkPos(here.offset(0, 0, -65536));
		ChunkPos beside = new ChunkPos(land.x + 1, land.z);
		level.getChunk(land.x, land.z);
		BlockPos edge = land.getBlockAt(15, here.getY(), 8);
		helper.assertTrue(!chunks.hasChunk(beside.x, beside.z), "Setup: nobody must have asked for the land beside");
		helper.assertTrue(FinishedChunks.areReadyForCollision(level, edge, edge),
				"Land nobody asked for holds a collision question up");
		chunks.addRegionTicket(ASKED_FOR, beside, 0, beside);
		try {
			Method update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
			update.setAccessible(true);
			update.invoke(chunks);
			helper.assertTrue(chunks.hasChunk(beside.x, beside.z) && chunks.getChunkNow(beside.x, beside.z) == null,
					"Setup: the land beside must be asked for and not there yet");
			helper.assertTrue(FinishedChunks.areReady(level, edge, edge)
					&& !FinishedChunks.areReadyForCollision(level, edge, edge), "The block past the box is not looked after");
			helper.assertTrue(FinishedChunks.areReadyForCollision(level, edge.west(), edge.west()),
					"A box away from the edge goes by the land beside");
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("ServerChunkCache.runDistanceManagerUpdates is not reachable", e);
		}
		finally {
			chunks.removeRegionTicket(ASKED_FOR, beside, 0, beside);
		}
		helper.succeed();
	}
}
