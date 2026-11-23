package rotp.core.gametest;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R772's server crash: a chunk losing its last ticket walks its entity sections, and a leave listener that removes another
 * entity of the section (Stand Bearing Creatures did it with a mob's Stand, with a third entity behind it in the section)
 * broke the walk with a ConcurrentModificationException that stopped the server.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EntitySectionWalkGameTests {
	private static final long ENTITY_TICKING_WAIT_NANOS = TimeUnit.SECONDS.toNanos(60);
	private static final long PAUSE_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

	private EntitySectionWalkGameTests() {}

	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 300)
	public static void removingAnEntityInItsLeaveEventWhileItsChunkLosesItsTicketKeepsTheServerUp(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
		// far from every plot, so this test's ticket is the only one on it
		ChunkPos far = new ChunkPos(origin.x + 400, origin.z + 400);
		BlockPos centre = far.getMiddleBlockPosition(helper.absolutePos(BlockPos.ZERO).getY());
		Pig[] pigs = new Pig[3];
		boolean[] left = new boolean[3];
		Consumer<EntityLeaveLevelEvent> listener = event -> {
			for (int i = 0; i < pigs.length; i++) {
				if (event.getEntity() == pigs[i]) {
					left[i] = true;
				}
			}
			if (event.getEntity() == pigs[0] && !pigs[1].isRemoved()) {
				pigs[1].discard();
			}
		};
		helper.assertTrue(level.setChunkForced(far.x, far.z, true), "Setup: the far chunk took no ticket");
		try {
			awaitEntityTicking(level, centre);
			for (int i = 0; i < pigs.length; i++) {
				pigs[i] = new Pig(EntityType.PIG, level);
				pigs[i].setNoAi(true);
				pigs[i].setNoGravity(true);
				pigs[i].moveTo(centre.getX() + 0.5D, centre.getY() + 0.5D, centre.getZ() + 0.5D, 0.0F, 0.0F);
				helper.assertTrue(level.addFreshEntity(pigs[i]), "Setup: pig " + i + " was not added");
			}
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityLeaveLevelEvent.class, listener);
		}
		finally {
			// the chunk loses its ticket whatever the setup did, so no forced chunk stays in the kept test world
			level.setChunkForced(far.x, far.z, false);
		}
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(left[0] && left[1] && left[2],
						"Every pig gets its leave, also the one removed on the way: " + left[0] + " " + left[1] + " " + left[2]))
				.thenExecute(() -> {
					NeoForge.EVENT_BUS.unregister(listener);
					helper.assertTrue(pigs[1].getRemovalReason() == Entity.RemovalReason.DISCARDED,
							"The listener's discard stands: " + pigs[1].getRemovalReason());
				})
				.thenSucceed();
	}

	/**
	 * Generating the far chunk and its neighbours is the world generator's work on its own threads, counted in real time,
	 * while the test server ticks as fast as it can: waited for in ticks it took 50 to 255 of the test's 300 alone and more in a
	 * full batch. It is waited for here as GameTestChunkMargin waits for a plot, running the server's chunk tasks without a
	 * tick, so the test's ticks are left for what it checks: the leaves the next tick brings.
	 */
	private static void awaitEntityTicking(ServerLevel level, BlockPos pos) {
		ServerChunkCache chunks = level.getChunkSource();
		long start = System.nanoTime();
		while (!level.isPositionEntityTicking(pos)) {
			if (System.nanoTime() - start >= ENTITY_TICKING_WAIT_NANOS) {
				throw new GameTestAssertException("Setup: the far chunk did not tick entities within 60 s");
			}
			if (!chunks.pollTask()) {
				LockSupport.parkNanos(PAUSE_NANOS);
			}
		}
	}
}
