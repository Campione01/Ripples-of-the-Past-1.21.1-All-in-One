package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.ServerBlockDestroyTracker;
import rotp.core.subsystems.ServerBlockDestroyTracker.BlockBreakResult;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Block damage that Stands and add-ons leave on blocks: its positions, ids, results and lifetime. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlockDestroyTrackerGameTests {
	private BlockDestroyTrackerGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCrackInAnUnloadedChunkLoadsNothing(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos near = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos far = near.offset(near.getX() > 0 ? -65536 : 65536, 0, near.getZ() > 0 ? -65536 : 65536);
		helper.assertTrue(!level.isLoaded(far), "Fixture: the far chunk was already loaded");
		ServerBlockDestroyTracker shared = tracker(level);
		ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, far, Blocks.STONE.defaultBlockState(), 0.5F);
		// a tracker of its own, so the other tests' cracks do not tick twice
		ServerBlockDestroyTracker own = new ServerBlockDestroyTracker(level);
		own.blockDestroy.put(far, shared.blockDestroy.remove(far));
		own.tickPost();
		helper.assertTrue(!level.isLoaded(far) && own.blockDestroy.isEmpty(),
				"A crack in an unloaded chunk loaded it: loaded " + level.isLoaded(far) + ", kept " + own.blockDestroy.size());
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aReplacedBlockDoesNotKeepTheOldCrack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ticked = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos hit = helper.absolutePos(new BlockPos(3, 1, 1));
		level.setBlockAndUpdate(ticked, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(hit, Blocks.STONE.defaultBlockState());
		ServerBlockDestroyTracker shared = tracker(level);
		try {
			ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, ticked, Blocks.STONE.defaultBlockState(), 0.5F);
			ServerBlockDestroyTracker own = new ServerBlockDestroyTracker(level);
			own.blockDestroy.put(ticked, shared.blockDestroy.remove(ticked));
			level.setBlockAndUpdate(ticked, Blocks.DIRT.defaultBlockState());
			own.tickPost();
			helper.assertTrue(own.blockDestroy.isEmpty(), "A crack on stone stayed on the dirt that replaced it");

			ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, hit, Blocks.STONE.defaultBlockState(), 0.5F);
			level.setBlockAndUpdate(hit, Blocks.DIRT.defaultBlockState());
			float progress = ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, hit,
					Blocks.DIRT.defaultBlockState(), 0.125F).progressNew;
			helper.assertTrue(progress == 0.125F, "A hit on the new dirt added to the stone's damage: " + progress);
		}
		finally {
			shared.blockDestroy.remove(ticked);
			shared.blockDestroy.remove(hit);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aMovedPositionKeepsItsCrack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		ServerBlockDestroyTracker shared = tracker(level);
		BlockPos.MutableBlockPos moving = pos.mutable();
		try {
			ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, moving, Blocks.STONE.defaultBlockState(), 0.25F);
			// as an area loop moves its cursor on
			moving.move(Direction.UP);
			helper.assertTrue(ServerBlockDestroyTracker.getBlockDestroyProgress(level, pos) == 0.25F,
					"The crack moved with the caller's position");
		}
		finally {
			shared.blockDestroy.remove(pos);
			shared.blockDestroy.remove(moving.immutable());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void crackIdsStayOutOfEntityIds(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		ServerBlockDestroyTracker shared = tracker(level);
		try {
			ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, pos, Blocks.STONE.defaultBlockState(), 0.25F);
			int id = shared.blockDestroy.get(pos).id;
			// vanilla sends a breaking entity's id with its crack
			helper.assertTrue(id < 0, "A Stand crack took id " + id + ", which a breaking entity can also have");
		}
		finally {
			shared.blockDestroy.remove(pos);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void eachHitGetsItsOwnResult(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos first = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos second = helper.absolutePos(new BlockPos(3, 1, 1));
		level.setBlockAndUpdate(first, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(second, Blocks.STONE.defaultBlockState());
		ServerBlockDestroyTracker shared = tracker(level);
		try {
			BlockBreakResult kept = ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, first,
					Blocks.STONE.defaultBlockState(), 0.25F);
			BlockBreakResult next = ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, second,
					Blocks.STONE.defaultBlockState(), 0.5F);
			helper.assertTrue(kept != next && kept.progressNew == 0.25F && kept.progressAdded == 0.25F,
					"A later hit changed an earlier hit's result to " + kept.progressNew);
		}
		finally {
			shared.blockDestroy.remove(first);
			shared.blockDestroy.remove(second);
		}
		helper.succeed();
	}

	private static ServerBlockDestroyTracker tracker(ServerLevel level) {
		return level.getData(ModDataAttachmentTypes.BLOCK_DESTROY.get());
	}
}
