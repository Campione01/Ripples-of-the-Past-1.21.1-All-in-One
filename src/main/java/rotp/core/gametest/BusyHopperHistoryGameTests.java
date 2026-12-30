package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistoryRuntime;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BusyHopperHistoryGameTests {
	private BusyHopperHistoryGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 100, batch = "jojo_ripples_surviving_mark_busy_hopper")
	public static void aBusyHopperKeepsOneCountAcrossTheEdge(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 51));
		new GameTestChunkTickets(helper).holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos inside = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		BlockPos outside = inside.west();
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, inside, outside));
		scene.level.setBlockAndUpdate(inside, Blocks.CHEST.defaultBlockState());
		scene.level.setBlockAndUpdate(outside, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(outside);
		hopper.setItem(0, new ItemStack(Items.DIAMOND, 6));
		hopper.setCooldown(30);
		var moves = HistoryRuntime.of(scene.server).items.moves;
		scene.open("plain_mark");
		helper.runAfterDelay(1, () -> {
			long plain = moves.bytes();
			hopper.setCooldown(0);
			Container chest = (Container) scene.level.getBlockEntity(inside);
			// The chest changes during the level tick. The item watch books that push at the end of the server tick.
			afterPush(scene, chest, 1, 8, () -> {
				helper.assertTrue(moves.bytes() == plain, "a plain mark recorded the hopper");
				WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_repeated"), null,
						new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
				afterPush(scene, chest, 2, 12, () -> {
					long one = moves.bytes();
					helper.assertTrue(one > plain, "the first watched push was not booked");
					afterPush(scene, chest, 6, 40, () -> {
						helper.assertValueEqual(moves.bytes(), one, "bytes after five equal pushes");
						helper.assertTrue(hopper.isEmpty(), "the hopper has not emptied");
						hopper.setCooldown(30);
						scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
						helper.runAfterDelay(1, () -> {
							scene.rewound();
							helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).countItem(Items.DIAMOND) == 1
									&& hopper.countItem(Items.DIAMOND) == 5, "the other five must be back in the hopper");
							helper.succeed();
						});
					});
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = "jojo_ripples_surviving_mark_shared_chest")
	public static void twoHoppersTakeTurnsAtOneChest(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 53));
		new GameTestChunkTickets(helper).holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos inside = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		BlockPos west = inside.west();
		BlockPos north = inside.north();
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, inside, west, north));
		scene.level.setBlockAndUpdate(inside, Blocks.CHEST.defaultBlockState());
		scene.level.setBlockAndUpdate(west, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
		scene.level.setBlockAndUpdate(north, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.SOUTH));
		Container chest = (Container) scene.level.getBlockEntity(inside);
		HopperBlockEntity first = (HopperBlockEntity) scene.level.getBlockEntity(west);
		HopperBlockEntity second = (HopperBlockEntity) scene.level.getBlockEntity(north);
		first.setItem(0, new ItemStack(Items.DIAMOND, 5));
		second.setItem(0, new ItemStack(Items.DIAMOND, 5));
		first.setCooldown(80);
		second.setCooldown(80);
		var moves = HistoryRuntime.of(scene.server).items.moves;
		WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_shared_chest"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
		helper.runAfterDelay(1, () -> {
			long empty = moves.bytes();
			first.setCooldown(0);
			second.setCooldown(5);
			afterPush(scene, chest, 2, 10, () -> {
				long both = moves.bytes();
				helper.assertTrue(both > empty && first.countItem(Items.DIAMOND) == 4 && second.countItem(Items.DIAMOND) == 4,
						"each hopper must have pushed once");
				afterPush(scene, chest, 10, 40, () -> {
					helper.assertValueEqual(moves.bytes(), both, "bytes after alternating pushes");
					helper.assertTrue(first.isEmpty() && second.isEmpty(), "both hoppers must be empty");
					first.setCooldown(30);
					scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
					helper.runAfterDelay(1, () -> {
						scene.rewound();
						helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).isEmpty()
								&& ((Container) scene.level.getBlockEntity(north)).countItem(Items.DIAMOND) == 5
								&& first.countItem(Items.DIAMOND) == 5, "each hopper must get back its own five");
						helper.succeed();
					});
				});
			});
		});
	}

	private static void afterPush(WorldHistoryScene scene, Container chest, int count, int ticks, Runnable step) {
		scene.when(() -> chest.countItem(Items.DIAMOND) == count, ticks, "chest reaches " + count,
				() -> scene.helper.runAfterDelay(1, step));
	}
}
