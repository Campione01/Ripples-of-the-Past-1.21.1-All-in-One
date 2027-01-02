package rotp.core.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.world.StandingPlaces;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandingPlacesGameTests {
	private StandingPlacesGameTests() {}

	@GameTest(template = "empty", batch = "standing_places")
	public static void theWholeBodyHasToFitOnFinishedGround(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		var level = scene.level;
		var small = EntityDimensions.scalable(0.6F, 1.8F);
		var large = small.scale(2.0F);
		BlockPos cell = scene.at(3, 2, 3);   // the template's own barriers reach to 2
		Vec3 feet = Vec3.atBottomCenterOf(cell);
		scene.floor(2);
		for (var size : List.of(small, large)) {
			helper.assertTrue(feet.equals(StandingPlaces.find(level, null, size, feet, feet.y, 1, 1, 1)),
					"An open floor moved a body of size " + size);
		}
		level.setBlock(cell, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 4), 2);
		helper.assertTrue(StandingPlaces.canStand(level, null, small, feet, feet.y), "Shallow water blocked a wader");
		var fish = EntityType.COD.create(level);
		helper.assertTrue(fish != null, "Missing cod");
		for (var liquid : List.of(Blocks.WATER, Blocks.LAVA)) {
			level.setBlock(cell, liquid.defaultBlockState(), 2);
			if (liquid == Blocks.WATER) {
				level.setBlock(cell.above(), Blocks.WATER.defaultBlockState(), 2);
				helper.assertTrue(StandingPlaces.canStand(level, fish, fish.getDimensions(fish.getPose()), feet, feet.y),
						"A fish could not stand under water");
			}
			helper.assertTrue(StandingPlaces.find(level, null, small, feet, feet.y, 0, 0, 0) == null,
					"Accepted " + liquid + " at the feet");
			Vec3 dry = StandingPlaces.find(level, null, small, feet, feet.y, 2, 0, 0);
			helper.assertTrue(dry != null && feet.distanceToSqr(dry) == 1,
					"Skipped the nearest dry block");
			level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
			level.setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2);
		}
		level.setBlock(cell.above(), Blocks.STONE.defaultBlockState(), 2);
		helper.assertFalse(StandingPlaces.canStand(level, null, small, feet, feet.y), "One block of headroom");
		level.setBlock(cell.above(), Blocks.AIR.defaultBlockState(), 2);
		level.setBlock(cell.east().above(3), Blocks.STONE.defaultBlockState(), 2);
		helper.assertTrue(StandingPlaces.canStand(level, null, small, feet, feet.y)
				&& !StandingPlaces.canStand(level, null, large, feet, feet.y), "Missed the large body's upper edge");
		level.setBlock(cell.east().above(3), Blocks.AIR.defaultBlockState(), 2);
		var border = level.getWorldBorder();
		double x = border.getCenterX(), z = border.getCenterZ(), width = border.getSize();
		try {
			border.setCenter(feet.x, feet.z);
			border.setSize(1);
			helper.assertTrue(StandingPlaces.canStand(level, null, small, feet, feet.y)
					&& !StandingPlaces.canStand(level, null, large, feet, feet.y), "Only the center was inside the border");
		}
		finally {
			border.setCenter(x, z);
			border.setSize(width);
		}
		var end = scene.server.getLevel(Level.END);
		helper.assertTrue(end != null, "Missing End");
		Vec3 voidEdge = new Vec3(280.5, 128, 8.5);
		new GameTestChunkTickets(helper, end).hold(voidEdge, voidEdge);
		helper.assertTrue(StandingPlaces.find(end, null, small, voidEdge, voidEdge.y, 1, 3, 1) == null,
				"Found a floor over the End void");
		var nether = scene.server.getLevel(Level.NETHER);
		helper.assertTrue(nether != null, "Missing Nether");
		BlockPos roof = new BlockPos(8, nether.getMinBuildHeight() + nether.getLogicalHeight() - 1, 8);
		new GameTestChunkTickets(helper, nether).holdChunk(new ChunkPos(roof));
		var before = nether.getBlockState(roof);
		try {
			nether.setBlock(roof, Blocks.BEDROCK.defaultBlockState(), 2);
			Vec3 top = Vec3.atBottomCenterOf(roof.above());
			helper.assertTrue(StandingPlaces.canStand(nether, null, small, top, top.y)
					&& StandingPlaces.find(nether, null, small, top, top.y - 6, 0, 0, 1) == null,
					"A start below the roof must stay below it");
		}
		finally {
			nether.setBlock(roof, before, 2);
		}
		helper.succeed();
	}
}
