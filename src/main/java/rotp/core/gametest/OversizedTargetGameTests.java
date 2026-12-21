package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OversizedTargetGameTests {
	private OversizedTargetGameTests() {}

	@GameTest(template = "empty", batch = "oversized_targets")
	public static void oversizedTargetFollowsLiveBoundsUntilDiscard(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = pig(helper);
		try {
			helper.assertTrue(level.addFreshEntity(pig), "Could not add the ordinary target");
			AABB body = pig.getBoundingBox();
			AABB high = body.move(0, 32, 0);
			pig.setBoundingBox(body.minmax(high));
			expect(helper, level, high, pig, true, "growth above the tracked section");
			pig.setBoundingBox(body);
			expect(helper, level, body, pig, false, "ordinary size restored");
			AABB east = body.move(32, 0, 0);
			pig.setBoundingBox(east);
			expect(helper, level, east, pig, true, "narrow off-centre box");
			pig.setBoundingBox(east.move(0, 0, 1));
			expect(helper, level, east, pig, false, "old box after movement");
			AABB moved = pig.getBoundingBox();
			expect(helper, level, moved, pig, true, "new box after movement");
			pig.discard();
			expect(helper, level, moved, pig, false, "discarded target");
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "oversized_targets")
	public static void oversizedTargetLeavesWithUnloadedChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = pig(helper);
		try {
			AABB edge = extend(pig);
			expect(helper, level, edge, pig, false, "untracked target");
			helper.assertTrue(level.addFreshEntity(pig), "Could not add the oversized target");
			expect(helper, level, edge, pig, true, "already wide on entry");
			pig.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			expect(helper, level, edge, pig, false, "chunk unload");
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "oversized_targets")
	public static void oversizedTargetChangesDimension(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerLevel nether = level.getServer().getLevel(Level.NETHER);
		helper.assertTrue(nether != null, "The test server needs a Nether");
		Pig pig = pig(helper);
		Entity arrived = null;
		try {
			helper.assertTrue(level.addFreshEntity(pig), "Could not add the travelling target");
			AABB edge = extend(pig);
			expect(helper, level, edge, pig, true, "before dimension change");
			new GameTestChunkTickets(helper, nether).holdChunk(new ChunkPos(pig.blockPosition()));
			arrived = pig.changeDimension(new DimensionTransition(nether, pig.position(), Vec3.ZERO,
					0, 0, DimensionTransition.DO_NOTHING));
			helper.assertTrue(arrived instanceof Pig && nether.getEntity(pig.getUUID()) == arrived && pig.isRemoved(),
					"The target must enter the tracked Nether chunk");
			AABB there = extend(arrived);
			expect(helper, level, edge, pig, false, "departed target");
			expect(helper, level, there, arrived, false, "target in a different dimension");
			expect(helper, nether, there, arrived, true, "target in its destination");
		}
		finally {
			if (arrived != null) {
				arrived.discard();
			}
			pig.discard();
		}
		helper.succeed();
	}

	private static Pig pig(GameTestHelper helper) {
		Pig pig = new Pig(EntityType.PIG, helper.getLevel());
		pig.setPos(Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(0, 8, 0));
		return pig;
	}

	private static AABB extend(Entity target) {
		AABB edge = target.getBoundingBox().move(-32, 0, 0);
		target.setBoundingBox(target.getBoundingBox().minmax(edge));
		return edge;
	}

	private static void expect(GameTestHelper helper, Level level, AABB area, Entity target,
			boolean present, String stage) {
		List<Entity> found = new ArrayList<>();
		try {
			// On a build without the supplement, exercise the original section query.
			var collect = Class.forName("rotp.core.api.entity.OversizedTargets")
					.getDeclaredMethod("collect", Level.class, AABB.class, Consumer.class);
			collect.setAccessible(true);
			collect.invoke(null, level, area, (Consumer<Entity>) found::add);
		}
		catch (ClassNotFoundException absent) {
			found.addAll(level.getEntities((Entity) null, area));
		}
		catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
		long count = found.stream().filter(e -> e == target).count();
		helper.assertTrue(count == (present ? 1 : 0), stage + " expected " + (present ? 1 : 0) + ", got " + count);
	}
}
