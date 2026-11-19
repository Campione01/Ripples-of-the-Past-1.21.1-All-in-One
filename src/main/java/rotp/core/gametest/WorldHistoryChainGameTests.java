package rotp.core.gametest;

import java.util.List;

import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.journal.BlockJournal;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service's checkpoint chain: a rewind of a fixed depth with no mark set beforehand (Bites the
 * Dust's second way). The chains here are a few ticks deep; the rule is the same at 6,000.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryChainGameTests {
	private static final String BATCH = "jojo_ripples_world_history_chain_";
	private static final int DEPTH = 6;
	private static final int STEP = 2;

	private WorldHistoryChainGameTests() {}

	private static ChainSession open(WorldHistoryScene scene, ChainRequest request) {
		OpenResult<ChainSession> result = WorldHistory.openChain(scene.server, request);
		scene.helper.assertTrue(result.opened(), "the chain must open, was refused: " + result.refusal());
		scene.track(result.session());
		return result.session();
	}

	// A chain takes a checkpoint every step. Its rewind lands on the newest one at least its depth old, so between the
	// depth and the depth plus a step back: what happened before that moment stays, what happened after it is undone.
	// The checkpoint the world landed on is handed over as a whole-world session of its own.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "lands")
	public static void aChainLandsBetweenItsDepthAndItsDepthPlusAStep(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos early = scene.at(1, 2, 1);
		BlockPos late = scene.at(3, 2, 1);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_lands"), DEPTH, STEP)
				.withRange(WholeWorldRequest.Range.ALL_LOADED));
		WholeWorldSession[] landing = new WholeWorldSession[1];
		int[] age = { -1 };
		String[] failure = new String[1];

		helper.runAfterDelay(1, () -> {
			helper.assertTrue(chain.running() && chain.checkpoints() == 1, "the first checkpoint is taken at once: "
					+ chain.checkpoints());
			helper.assertTrue(!chain.canRewind() && chain.landingAge() == -1
					&& chain.prepareRewind(RewindRequest.EVERYTHING).refusal() == HistoryRefusal.NO_CHECKPOINT,
					"a chain that is not as deep as its depth yet cannot rewind");
			// one tick after the chain began: older than any landing of this test
			level.setBlockAndUpdate(early, Blocks.GOLD_BLOCK.defaultBlockState());
		});
		helper.runAfterDelay(5, () -> level.setBlockAndUpdate(late, Blocks.STONE.defaultBlockState()));
		helper.runAfterDelay(9, () -> {
			age[0] = chain.landingAge();
			helper.assertTrue(chain.canRewind() && age[0] >= DEPTH && age[0] < DEPTH + STEP,
					"a rewind would land between the depth and the depth plus a step back: " + age[0]);
			helper.assertTrue(chain.checkpoints() > HistorySettings.maxSessions()
					&& WorldHistory.canOpenWholeWorld(scene.server) == HistoryRefusal.NONE
					&& WorldHistory.sessions(scene.server).equals(List.of(chain)),
					"its checkpoints are its own: they take no whole-world session's place and are not listed");
			WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction rewind = chain.prepareRewind(RewindRequest.EVERYTHING);
				if (!rewind.run()) {
					failure[0] = "the chain's rewind did not run: " + rewind.refusal();
					return;
				}
				landing[0] = chain.takeLanding();
				if (landing[0] != null) {
					scene.track(landing[0]);
				}
			});
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(failure[0] == null, failure[0]);
			helper.assertTrue(level.getBlockState(early).is(Blocks.GOLD_BLOCK),
					"what happened before the landing's moment stays");
			helper.assertTrue(level.getBlockState(late).isAir(), "what happened after it is undone");
			helper.assertTrue(landing[0] != null && landing[0].state() == HistorySession.State.OPEN
					&& chain.takeLanding() == null, "the landing is handed over once, as an open whole-world session");
			helper.assertTrue(WorldHistory.sessions(scene.server).contains(landing[0]), "and is a session of its own now");
			helper.assertTrue(!chain.canRewind() && chain.state() == HistorySession.State.OPEN,
					"the chain goes on and is not deep enough again yet");
			level.setBlockAndUpdate(early, Blocks.DIAMOND_BLOCK.defaultBlockState());
		});
		helper.runAfterDelay(11, () -> scene.rewind(landing[0], RewindRequest.EVERYTHING));
		helper.runAfterDelay(12, () -> {
			scene.rewound();
			helper.assertTrue(level.getBlockState(early).is(Blocks.GOLD_BLOCK),
					"a later rewind of the landing puts the world back to the landing");
			helper.succeed();
		});
	}

	// While no online player needs it the chain holds nothing and no hook of the service is on.
	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "needed")
	public static void aChainRunsOnlyWhileAPlayerNeedsIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		boolean[] unlocked = { false };
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_needed"), DEPTH, STEP)
				.neededBy(player -> unlocked[0]));
		scene.player(2.5, 2.0, 2.5);

		helper.runAfterDelay(2, () -> {
			helper.assertTrue(!chain.running() && chain.checkpoints() == 0 && chain.usage().bytes() == 0L,
					"with nobody who needs it online the chain takes no checkpoint");
			helper.assertTrue(!HistoryRuntime.anySession && !BlockJournal.active, "and no hook of the service is on");
			unlocked[0] = true;
			scene.when(() -> chain.running() && chain.checkpoints() > 0, 25, "the chain starts for a player who needs it",
					() -> {
						helper.assertTrue(chain.usage().players() >= 1, "its checkpoints hold the players");
						unlocked[0] = false;
						scene.when(() -> !chain.running() && chain.checkpoints() == 0, 25,
								"the chain drops what it holds when nobody needs it any more", () -> {
									helper.assertTrue(!HistoryRuntime.anySession && !BlockJournal.active,
											"and the service's hooks are off again");
									helper.succeed();
								});
					});
		});
	}

	// Over its cap a chain drops its oldest checkpoints. It then is not deep enough to rewind, and says so.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cap")
	public static void aChainOverItsCapDropsItsOldestCheckpoints(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		scene.afterTest(() -> HistorySettings.setChainCapForTest(null));
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_cap"), DEPTH, STEP)
				.withRange(WholeWorldRequest.Range.ALL_LOADED));

		helper.runAfterDelay(7, () -> {
			int held = chain.checkpoints();
			long bytes = chain.usage().bytes();
			helper.assertTrue(held >= 3 && bytes > 0L, "Fixture: the chain holds several checkpoints: " + held);
			// room for one checkpoint and a half
			HistorySettings.setChainCapForTest(bytes / held * 3L / 2L);
		});
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(chain.checkpoints() <= 2 && chain.usage().bytes() <= HistorySettings.chainMaxBytes(),
					"the oldest checkpoints were dropped until the chain was under its cap: " + chain.checkpoints());
			helper.assertTrue(!chain.canRewind()
					&& chain.prepareRewind(RewindRequest.EVERYTHING).refusal() == HistoryRefusal.NO_CHECKPOINT,
					"and the chain, which would be deep enough by now, cannot rewind");
			helper.assertTrue(chain.state() == HistorySession.State.OPEN && chain.running(), "it goes on all the same");
			helper.succeed();
		});
	}
}
