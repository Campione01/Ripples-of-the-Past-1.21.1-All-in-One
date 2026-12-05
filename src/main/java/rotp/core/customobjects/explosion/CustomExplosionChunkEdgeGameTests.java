package rotp.core.customobjects.explosion;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.impl.stands.magiciansred.MRCrossfireHurricaneEntity;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomExplosionChunkEdgeGameTests {
	private CustomExplosionChunkEdgeGameTests() {}

	@NoGameTestChunkMargin
	@GameTest(template = "empty", batch = "custom_explosion_chunk_edge")
	public static void crossfireRayStopsAtAnUnloadedChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerChunkCache chunks = level.getChunkSource();
		BlockPos cell = helper.absolutePos(BlockPos.ZERO);
		ChunkPos home = new ChunkPos(cell);
		int direction = home.x < 0 ? -1 : 1;
		int coldX = home.x;
		while (Math.abs(coldX - home.x) < 40 && chunks.getChunkNow(coldX, home.z) != null) {
			coldX += direction;
		}
		ChunkPos cold = new ChunkPos(coldX, home.z);
		ChunkPos loaded = new ChunkPos(coldX - direction, home.z);
		LevelChunk loadedChunk = chunks.getChunkNow(loaded.x, loaded.z);
		helper.assertTrue(loadedChunk != null && chunks.getChunkNow(cold.x, cold.z) == null,
				"Fixture: could not find a loaded chunk next to an unavailable one");

		BlockPos edge = new BlockPos(direction > 0 ? loaded.getMaxBlockX() : loaded.getMinBlockX(),
				cell.getY() + 32, loaded.getMiddleBlockZ());
		Vec3 center = Vec3.atCenterOf(edge);
		int sectionX = edge.getX() & 15;
		int sectionY = edge.getY() & 15;
		int sectionZ = edge.getZ() & 15;
		LevelChunkSection section = loadedChunk.getSection(loadedChunk.getSectionIndex(edge.getY()));
		BlockState original = section.setBlockState(sectionX, sectionY, sectionZ, Blocks.DIRT.defaultBlockState());
		try {
			CustomExplosion explosion = new MRCrossfireHurricaneEntity.CrossfireHurricaneExplosion(
					level, null, null, center.x, center.y, center.z, 3.0F, true, CustomExplosion.BlockInteraction.KEEP);
			LongOpenHashSet touched = new LongOpenHashSet();
			float resistance = explosion.lithiumTraverseBlock(2.0F, edge.getX(), edge.getY(), edge.getZ(), touched);
			helper.assertTrue(resistance == (0.5F + 0.3F) * 0.3F && touched.contains(edge.asLong()),
					"Crossfire must still read and apply blast resistance to the loaded dirt block");

			touched.clear();
			explosion.lithiumPerformRayCast(RandomSource.create(0L), direction, 0, 0, touched);
			helper.assertTrue(chunks.getChunkNow(cold.x, cold.z) == null,
					"Crossfire ray loaded an unavailable chunk " + cold);
			helper.assertTrue(touched.size() == 1 && touched.contains(edge.asLong()),
					"Crossfire ray must retain the loaded block and exclude unavailable fire positions");

			BlockPos next = edge.offset(direction, 0, 0);
			float coldResistance = explosion.lithiumTraverseBlock(2.0F, next.getX(), next.getY(), next.getZ(), touched);
			helper.assertTrue(coldResistance >= 2.0F && touched.size() == 1,
					"An unavailable block must stop the ray without adding a position");
		}
		finally {
			section.setBlockState(sectionX, sectionY, sectionZ, original);
		}
		helper.succeed();
	}
}
