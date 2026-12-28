package rotp.core.gametest;

import java.io.DataOutput;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.journal.BlockJournal;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.ModConfigSpec;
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
	private static final int IMAGE_BYTES = 262_144;
	// GameTestChunkTickets.offGridCell: no other test's lane is near
	private static final int SHARE_LANE = 90;

	private WorldHistoryChainGameTests() {}

	private static ChainSession open(WorldHistoryScene scene, ChainRequest request) {
		OpenResult<ChainSession> result = WorldHistory.openChain(scene.server, request);
		scene.helper.assertTrue(result.opened(), "the chain must open, was refused: " + result.refusal());
		scene.track(result.session());
		return result.session();
	}

	// A fixed large image for sharing, or one distinct version per source and tick for controlled pressure.
	private static final class Samples implements HistoryParticipant {
		private final boolean stable;
		private int size = IMAGE_BYTES;
		private HistorySession latest;
		private long capturedAt;
		private long restoredAt = -1L;
		private int restoredBytes;
		private int applies;
		private int captures;
		private boolean failing;

		Samples(WorldHistoryScene scene, boolean stable) {
			this.stable = stable;
			HistoryParticipants.register(this);
			scene.afterTest(() -> HistoryParticipants.unregister(id()));
			scene.afterTest(() -> HistorySettings.setChainCapForTest(null));
		}

		@Override
		public ResourceLocation id() {
			return JojoMod.resLoc("gametest_chain_samples");
		}

		@Override
		public CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
			captures++;
			latest = session;
			capturedAt = HistoryRuntime.of(server).worldClock();
			CompoundTag tag = failing ? new Unwritable() : new CompoundTag();
			tag.putByteArray("Payload", new byte[size]);
			if (!stable) {
				tag.putLong("Clock", capturedAt);
				tag.putString("Source", session.source().toString());
			}
			return tag;
		}

		@Override
		public AtomicRollbackJournal.Entry prepareRestore(MinecraftServer server, HistorySession session,
				CompoundTag marked, RewindRequest request) {
			long previous = restoredAt;
			return AtomicRollbackJournal.entry("gametest_chain_samples", () -> {
				applies++;
				restoredAt = marked.getLong("Clock");
				restoredBytes = marked.getByteArray("Payload").length;
			}, () -> restoredAt = previous);
		}
	}

	// Data that cannot be written, as a broken mod's might be: the mark holding it fails.
	private static final class Unwritable extends CompoundTag {
		@Override
		public void write(DataOutput output) {
			throw new IllegalStateException("gametest: this sample cannot be written");
		}
	}

	// The config value itself, put back when the test ends.
	private static ModConfigSpec.ConfigValue<Integer> entityLimit(WorldHistoryScene scene) {
		ModConfigSpec.ConfigValue<Integer> limit = HistorySettings.SPEC.getValues()
				.get(List.of("Whole-world rewind", "maxEntitiesAtMark"));
		int previous = limit.get();
		scene.afterTest(() -> limit.set(previous));
		return limit;
	}

	private static void crowd(GameTestHelper helper, ModConfigSpec.ConfigValue<Integer> limit) {
		helper.spawn(EntityType.ARMOR_STAND, 1, 2, 1);
		helper.spawn(EntityType.ARMOR_STAND, 3, 2, 3);
		limit.set(1);
	}

	// Measure the actual union and leave room for small changes, but less than one new participant version.
	private static void limitAfter(WorldHistoryScene scene, int points, ChainSession... chains) {
		scene.helper.runAfterDelay(1 + (points - 1) * STEP, () -> {
			for (ChainSession chain : chains) {
				scene.helper.assertTrue(chain.checkpoints() == points, "expected " + points + " samples before limiting");
			}
			long measured = HistoryRuntime.of(scene.server).chainBytes();
			scene.helper.assertTrue(measured >= (long) points * chains.length * IMAGE_BYTES,
					"the distinct participant versions must be charged: " + measured);
			HistorySettings.setChainCapForTest(measured + IMAGE_BYTES / 2L);
		});
	}

	private static void rewindChain(WorldHistoryScene scene, ChainSession chain, Samples samples) {
		rewindChain(scene, chain, samples, () -> {});
	}

	private static void rewindChain(WorldHistoryScene scene, ChainSession chain, Samples samples, Runnable check) {
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		long[] target = { -1L };
		WholeWorldSession[] landing = new WholeWorldSession[1];
		scene.helper.assertTrue(WorldHistory.runAtSafePoint(scene.server, () -> {
			int age = chain.landingAge();
			if (age >= DEPTH) {
				target[0] = runtime.worldClock() - age;
				if (chain.prepareRewind(RewindRequest.EVERYTHING).run()) {
					landing[0] = chain.takeLanding();
					if (landing[0] != null) {
						scene.track(landing[0]);
					}
				}
			}
		}), "the chain rewind must be queued");
		scene.helper.runAfterDelay(1, () -> {
			scene.helper.assertTrue(landing[0] != null && landing[0].state() == HistorySession.State.OPEN
					&& samples.applies == 1 && samples.restoredBytes == IMAGE_BYTES && runtime.worldClock() == target[0]
					&& (samples.stable || samples.restoredAt == target[0]),
					"the restored image and world clock must match the promised deep landing: " + target[0]);
			scene.helper.assertTrue(runtime.chainBytes() == 0L && runtime.wholeWorldBytes() == landing[0].usage().bytes()
					&& runtime.wholeWorldBytes() >= IMAGE_BYTES, "the independent landing must own the sample now");
			check.run();
			scene.helper.succeed();
		});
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
									helper.assertTrue(chain.usage().bytes() == 0L && HistoryRuntime.of(scene.server).chainBytes() == 0L
											&& !HistoryRuntime.anySession && !BlockJournal.active,
											"and the service's hooks are off again");
									helper.succeed();
								});
					});
		});
	}

	// Only what this test controls is sampled: its participant, and near its own player, off the grid in a lane of its
	// own, its barrel. Elsewhere in the shared game test world other tests' creatures and blocks change between samples.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "share")
	public static void thirteenUnchangedCheckpointsShareTheirImages(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		Samples samples = new Samples(scene, true);
		samples.size = 4 * IMAGE_BYTES;
		ChunkPos own = new ChunkPos(GameTestChunkTickets.offGridCell(helper, SHARE_LANE));
		new GameTestChunkTickets(helper).holdChunk(own);
		BlockPos barrel = own.getBlockAt(8, scene.at(0, 2, 0).getY(), 8);
		BlockState was = level.getBlockState(barrel);
		scene.afterTest(() -> {
			Clearable.tryClear(level.getBlockEntity(barrel));
			level.setBlock(barrel, was, Block.UPDATE_CLIENTS);
		});
		level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
		level.getBlockEntity(barrel).getPersistentData().putByteArray("Payload", new byte[samples.size]);
		ServerPlayer viewer = scene.player(2.5, 2.0, 2.5);
		viewer.teleportTo(level, barrel.getX() + 0.5, barrel.getY() + 1.0, barrel.getZ() + 0.5, 0.0F, 0.0F);
		// what the flat world grew there (a village's creatures) is not the test's
		level.getEntitiesOfClass(Entity.class, new AABB(barrel).inflate(64.0, 512.0, 64.0), entity -> !(entity instanceof Player))
				.forEach(Entity::discard);
		ChainSession[] chain = new ChainSession[1];
		long[] first = new long[1];
		// a player's view follows him with the chunk map's next tick: the chain waits for it
		helper.runAfterDelay(2, () -> chain[0] = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_share"), 24, STEP)
				.withRange(WholeWorldRequest.Range.NEAR_PLAYERS)));
		helper.runAfterDelay(3, () -> {
			first[0] = chain[0].usage().bytes();
			helper.assertTrue(chain[0].checkpoints() == 1 && first[0] >= 2L * samples.size,
					"both the barrel and participant must be sampled: " + first[0]);
		});
		helper.runAfterDelay(27, () -> {
			long total = chain[0].usage().bytes();
			helper.assertTrue(chain[0].checkpoints() == 13 && chain[0].usage().blockEntities() >= 13,
					"all thirteen checkpoints must still have their own barrel record");
			helper.assertTrue(total >= 2L * samples.size && total < 2 * first[0]
					&& HistoryRuntime.of(scene.server).chainBytes() == total,
					"unchanged images must be charged once across thirteen checkpoints: " + first[0] + " -> " + total);
			chain[0].close();
			helper.assertTrue(HistoryRuntime.of(scene.server).chainBytes() == 0L, "closing the chain releases its images");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "union")
	public static void twoChainsCountTheUnionOfTheirImages(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, true);
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ChainSession first = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_first"), DEPTH, STEP));
		ChainSession second = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_second"), DEPTH, STEP));
		helper.runAfterDelay(DEPTH + 1, () -> {
			long one = first.usage().bytes();
			long two = second.usage().bytes();
			long both = runtime.chainBytes();
			helper.assertTrue(one >= IMAGE_BYTES && two >= IMAGE_BYTES && both >= Math.max(one, two)
					&& both <= one + two - IMAGE_BYTES, "the chains share one payload: " + one + " + " + two + " -> " + both);
			first.close();
			helper.assertTrue(second.canRewind() && second.usage().bytes() == two && runtime.chainBytes() == two,
					"the second chain still holds the entire image");
			rewindChain(scene, second, samples);
		});
	}

	// A single surviving checkpoint must never become an indefinitely old landing.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cap")
	public static void aChainOverItsCapDropsItsOldestCheckpoints(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_cap"), DEPTH, STEP));
		limitAfter(scene, 1, chain);
		helper.runAfterDelay(DEPTH + STEP + 1, () -> {
			helper.assertTrue(chain.checkpoints() < 2 && chain.usage().bytes() <= HistorySettings.chainMaxBytes(),
					"the cap holds less than a pair: " + chain.checkpoints());
			helper.assertTrue(!chain.canRewind() && chain.landingAge() == -1
					&& chain.prepareRewind(RewindRequest.EVERYTHING).refusal() == HistoryRefusal.NO_CHECKPOINT,
					"a chain without room for a pair cannot rewind");
			helper.assertTrue(chain.state() == HistorySession.State.OPEN && chain.running(), "it goes on all the same");
			HistorySettings.setChainCapForTest(null);
		});
		helper.runAfterDelay(2 * DEPTH + 2 * STEP + 1, () -> {
			helper.assertTrue(chain.canRewind() && chain.landingAge() >= DEPTH,
					"the chain must recover after the cap is lifted");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "thin")
	public static void aThinnedChainKeepsADeepLandingAndTheNewestSample(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_thin"), DEPTH, STEP));
		limitAfter(scene, 3, chain);
		helper.runAfterDelay(DEPTH + 1, () -> {
			helper.assertTrue(chain.checkpoints() == 3 && chain.usage().bytes() <= HistorySettings.chainMaxBytes()
					&& chain.canRewind() && chain.landingAge() == DEPTH, "thinning must preserve the first deep landing");
			helper.assertTrue(samples.capturedAt == HistoryRuntime.of(scene.server).worldClock()
					&& samples.latest.state() == HistorySession.State.OPEN, "the newest sample must survive thinning");
			rewindChain(scene, chain, samples);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "pair")
	public static void aTwoPointChainAdvancesItsLanding(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_pair"), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		long[] previous = { -1L };
		for (int depth = 1; depth <= 4; depth++) {
			helper.runAfterDelay(depth * DEPTH + 1, () -> {
				int age = chain.landingAge();
				long target = runtime.worldClock() - age;
				helper.assertTrue(chain.checkpoints() == 2 && chain.usage().bytes() <= HistorySettings.chainMaxBytes()
						&& chain.canRewind() && age >= DEPTH && target > previous[0],
						"a pair must keep advancing its deep landing: " + previous[0] + " -> " + target + ", age " + age);
				previous[0] = target;
			});
		}
		helper.runAfterDelay(4 * DEPTH + 2, () -> rewindChain(scene, chain, samples));
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "pair_schedule")
	public static void twoPointModeSamplesOnlyWhenTheSuccessorMatures(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_pair_schedule"), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		for (int cycle = 1; cycle <= 4; cycle++) {
			int expected = 3 + cycle;
			helper.runAfterDelay(2 * STEP + cycle * DEPTH + 1, () -> {
				helper.assertTrue(chain.checkpoints() == 2 && chain.landingAge() == DEPTH
						&& samples.captures == expected && samples.latest.state() == HistorySession.State.OPEN,
						"two-point rotation expected " + expected + " captures, got " + samples.captures
								+ ", age " + chain.landingAge());
			});
		}
		helper.runAfterDelay(2 * STEP + 4 * DEPTH + 2, helper::succeed);
	}

	// Two-point mode is for a budget that holds no more: once a third sample fits again, the chain samples every step.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "pair_exit")
	public static void twoPointModeEndsWhenMemoryFreesUp(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_pair_exit"), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		helper.runAfterDelay(2 * STEP + 1, () -> {
			helper.assertTrue(chain.checkpoints() == 2 && samples.captures == 3,
					"fixture: the budget must leave the chain a pair, " + chain.checkpoints() + " points");
			samples.size = IMAGE_BYTES / 8;
		});
		helper.runAfterDelay(2 * STEP + 2 * DEPTH + 4, () -> {
			int age = chain.landingAge();
			helper.assertTrue(chain.checkpoints() > 2 && age >= DEPTH && age < DEPTH + STEP,
					"with room again the chain must leave two-point mode: " + chain.checkpoints() + " points, age " + age);
			helper.succeed();
		});
	}

	// A small newest point does not end two-point mode while the sample after it did not fit: no retake every step.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "pair_kept")
	public static void twoPointModeOutlastsASmallPointWhoseSuccessorDidNotFit(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_pair_kept"), DEPTH, STEP));
		helper.runAfterDelay(STEP, () -> samples.size = IMAGE_BYTES / 8);
		helper.runAfterDelay(STEP + 1, () -> {
			helper.assertTrue(chain.checkpoints() == 2, "fixture: two samples before limiting");
			HistorySettings.setChainCapForTest(HistoryRuntime.of(scene.server).chainBytes() + IMAGE_BYTES / 2L);
			samples.size = IMAGE_BYTES;
		});
		helper.runAfterDelay(2 * STEP + 1, () -> helper.assertTrue(chain.checkpoints() == 2 && samples.captures == 3
				&& samples.latest.state() == HistorySession.State.CLOSED,
				"fixture: the full sample after the small one must be dropped, captures " + samples.captures));
		helper.runAfterDelay(4 * STEP, () -> helper.assertTrue(samples.captures == 3,
				"a sample the budget just refused must not be taken again at the next step: " + samples.captures));
		helper.runAfterDelay(4 * STEP + 1, () -> {
			helper.assertTrue(samples.captures == 4 && chain.checkpoints() == 2
					&& samples.latest.state() == HistorySession.State.OPEN,
					"the pair must advance when its successor matures: captures " + samples.captures);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "growing")
	public static void growingSamplesCannotKeepAnExpiredLanding(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_growing"), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		for (int tick = 5; tick <= 4 * DEPTH; tick++) {
			int elapsed = tick;
			helper.runAfterDelay(tick, () -> {
				samples.size = IMAGE_BYTES + Math.min(IMAGE_BYTES, (elapsed - 4) * (IMAGE_BYTES / 8));
				if (elapsed < 2 * STEP + DEPTH + 1) return;
				int age = chain.landingAge();
				HistoryRefusal reason = HistoryRuntime.checkpointRefusal(chain);
				helper.assertTrue(age >= DEPTH && age < 2 * DEPTH && reason == HistoryRefusal.NONE
						|| age == -1 && reason == HistoryRefusal.BUDGET,
						"growing world stranded an old landing at tick " + elapsed + ": age=" + age + ", " + reason);
				if (elapsed == 2 * STEP + 2 * DEPTH) {
					helper.assertTrue(samples.captures == 5, "an unaffordable successor must be tried once more, then not "
							+ "before the deadline: " + samples.captures + " captures");
				}
				if (elapsed == 2 * STEP + DEPTH + 1) {
					helper.assertTrue(age == DEPTH && samples.latest.state() == HistorySession.State.CLOSED,
							"the first oversized pair must leave its deep predecessor usable");
				}
			});
		}
		helper.runAfterDelay(4 * DEPTH + 1, () -> {
			helper.assertTrue(!chain.canRewind() && HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.BUDGET,
					"an unaffordable pair must retire its expired landing");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "starved_oversized")
	public static void aStarvedLandingExpiresWhenTheNextSampleCannotFitAlone(GameTestHelper helper) {
		starvedLandingExpires(helper, "starved_oversized", () -> Math.toIntExact(HistorySettings.chainMaxBytes() + 1L),
				HistoryRefusal.BUDGET);
	}

	// The later samples fit and are kept, but none of them is old enough when the landing expires.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "starved_small")
	public static void aStarvedLandingExpiresEvenWhenTheNextSampleFitsBesideIt(GameTestHelper helper) {
		starvedLandingExpires(helper, "starved_small", () -> IMAGE_BYTES / 4, HistoryRefusal.NO_CHECKPOINT);
	}

	// The budget took the successor of the deep landing: at twice the depth that landing is gone, whatever comes next.
	private static void starvedLandingExpires(GameTestHelper helper, String name, IntSupplier laterSize,
			HistoryRefusal expired) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_" + name), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		helper.runAfterDelay(2 * STEP + DEPTH, () -> samples.size = 2 * IMAGE_BYTES);
		helper.runAfterDelay(2 * STEP + DEPTH + 1, () -> {
			helper.assertTrue(chain.landingAge() == DEPTH && samples.latest.state() == HistorySession.State.CLOSED,
					"fixture: the large successor must be dropped and its landing kept, age " + chain.landingAge());
			samples.size = laterSize.getAsInt();
		});
		helper.runAfterDelay(2 * STEP + 2 * DEPTH, () -> helper.assertTrue(chain.landingAge() == 2 * DEPTH - 1
				&& samples.captures == 6, "the starved landing stays until twice the depth: age " + chain.landingAge()
						+ ", captures " + samples.captures));
		helper.runAfterDelay(2 * STEP + 2 * DEPTH + 1, () -> {
			helper.assertTrue(samples.captures == 7 && !chain.canRewind()
					&& HistoryRuntime.checkpointRefusal(chain) == expired,
					"at twice the depth the starved landing must expire: age " + chain.landingAge() + ", "
							+ HistoryRuntime.checkpointRefusal(chain) + ", captures " + samples.captures);
			helper.succeed();
		});
	}

	// A single sample that does not fit beside the landing costs the chain one step, not a depth.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "passing_peak")
	public static void aPassingPeakCostsTwoPointModeOneStep(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_passing_peak"), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		long[] retry = { -1L };
		int[] unusable = { 0 };
		helper.runAfterDelay(2 * STEP + DEPTH, () -> samples.size = 2 * IMAGE_BYTES);
		helper.runAfterDelay(2 * STEP + DEPTH + 1, () -> {
			helper.assertTrue(chain.landingAge() == DEPTH && samples.latest.state() == HistorySession.State.CLOSED,
					"fixture: the large successor must be dropped and its landing kept, age " + chain.landingAge());
			samples.size = IMAGE_BYTES;
		});
		helper.runAfterDelay(2 * STEP + DEPTH + 3, () -> {
			retry[0] = samples.capturedAt;
			helper.assertTrue(samples.captures == 5 && retry[0] == runtime.worldClock()
					&& samples.latest.state() == HistorySession.State.OPEN,
					"the dropped successor must be tried again a step later: captures " + samples.captures);
		});
		for (int tick = 2 * STEP + DEPTH + 1; tick <= 2 * STEP + 3 * DEPTH; tick++) {
			helper.runAfterDelay(tick, () -> {
				if (!chain.canRewind()) unusable[0]++;
			});
		}
		helper.runAfterDelay(2 * STEP + 2 * DEPTH + STEP + 1, () -> {
			int age = chain.landingAge();
			helper.assertTrue(age == DEPTH && runtime.worldClock() - age == retry[0],
					"the retried sample must be the next landing: age " + age + ", " + HistoryRuntime.checkpointRefusal(chain));
		});
		helper.runAfterDelay(2 * STEP + 3 * DEPTH + 1, () -> {
			helper.assertTrue(unusable[0] <= STEP, "the peak may cost one step, not " + unusable[0] + " ticks");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "oversized_stream")
	public static void samplesTooLargeForTheBudgetRetireTheLastLandingAtTwiceTheDepth(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_stream"), DEPTH, STEP));
		limitAfter(scene, 4, chain);
		helper.runAfterDelay(DEPTH + 2, () -> {
			helper.assertTrue(chain.canRewind() && samples.captures == 4, "fixture: the chain needs a deep landing");
			samples.size = Math.toIntExact(HistorySettings.chainMaxBytes() + 1L);
		});
		helper.runAfterDelay(3 * DEPTH, () -> {
			helper.assertTrue(chain.canRewind() && chain.landingAge() == 2 * DEPTH - 1
					&& samples.latest.state() == HistorySession.State.CLOSED,
					"the last landing stays until twice the depth: age " + chain.landingAge());
		});
		helper.runAfterDelay(3 * DEPTH + 1, () -> {
			helper.assertTrue(!chain.canRewind() && HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.BUDGET,
					"a landing without an affordable successor must expire at twice the depth: age "
							+ chain.landingAge() + ", " + HistoryRuntime.checkpointRefusal(chain));
			helper.succeed();
		});
	}

	// DESIGN 3.6: too many entities stop the samples, not the budget, so the last landing stays usable as it ages.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "entity_limit")
	public static void tooManyEntitiesLeaveTheLastLandingUsable(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ModConfigSpec.ConfigValue<Integer> limit = entityLimit(scene);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_entity_limit"), DEPTH, STEP));
		helper.runAfterDelay(DEPTH + 1, () -> {
			helper.assertTrue(chain.canRewind() && samples.captures == 4, "fixture: the chain needs a deep landing");
			crowd(helper, limit);
		});
		helper.runAfterDelay(3 * DEPTH + 1, () -> {
			int age = chain.landingAge();
			helper.assertTrue(samples.captures == 4 && chain.canRewind() && age >= 2 * DEPTH
					&& HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.NONE
					&& HistoryRuntime.rewindRefusal(chain) == HistoryRefusal.NONE,
					"an entity limit alone must not retire the landing: age " + age + ", captures " + samples.captures);
			helper.succeed();
		});
	}

	// DESIGN 3.5: a sample that fails is lost alone, not the landing before it, which stays usable as it ages.
	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "failing")
	public static void failingSamplesLeaveTheLastLandingUsable(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_failing"), DEPTH, STEP));
		helper.runAfterDelay(DEPTH + 1, () -> {
			helper.assertTrue(chain.canRewind() && samples.captures == 4, "fixture: the chain needs a deep landing");
			samples.failing = true;
		});
		helper.runAfterDelay(3 * DEPTH + 1, () -> {
			int age = chain.landingAge();
			helper.assertTrue(samples.captures > 4 && samples.latest.state() == HistorySession.State.CLOSED
					&& samples.latest.closeReason() == HistoryCloseReason.FAILED,
					"fixture: the later samples must fail, captures " + samples.captures);
			helper.assertTrue(chain.canRewind() && age >= 2 * DEPTH
					&& HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.NONE
					&& HistoryRuntime.rewindRefusal(chain) == HistoryRefusal.NONE,
					"failed samples alone must not retire the landing: age " + age);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "miss_then_entities")
	public static void tooManyEntitiesAfterABudgetMissLeaveTheLandingUsable(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ModConfigSpec.ConfigValue<Integer> limit = entityLimit(scene);
		missThenStall(scene, "miss_then_entities", samples -> crowd(helper, limit), false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "miss_then_failures")
	public static void failingSamplesAfterABudgetMissLeaveTheLandingUsable(GameTestHelper helper) {
		missThenStall(new WorldHistoryScene(helper), "miss_then_failures", samples -> samples.failing = true, true);
	}

	// DESIGN 3.5/3.6 also after a budget miss: the budget dropped the successor, its retry was kept, then no sample
	// can be taken at all. The landing must not expire at twice the depth; the retry takes over and grows older.
	private static void missThenStall(WorldHistoryScene scene, String name, Consumer<Samples> stall, boolean attempted) {
		GameTestHelper helper = scene.helper;
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_" + name), DEPTH, STEP));
		limitAfter(scene, 2, chain);
		helper.runAfterDelay(2 * STEP + DEPTH, () -> samples.size = 2 * IMAGE_BYTES);
		helper.runAfterDelay(2 * STEP + DEPTH + 1, () -> {
			helper.assertTrue(chain.landingAge() == DEPTH && samples.latest.state() == HistorySession.State.CLOSED,
					"fixture: the large successor must be dropped and its landing kept, age " + chain.landingAge());
			samples.size = IMAGE_BYTES;
		});
		helper.runAfterDelay(2 * STEP + DEPTH + 3, () -> {
			helper.assertTrue(samples.captures == 5 && samples.latest.state() == HistorySession.State.OPEN,
					"fixture: the retried successor must be kept, captures " + samples.captures);
			stall.accept(samples);
		});
		for (int tick = 2 * STEP + DEPTH + 4; tick < 2 * STEP + 4 * DEPTH + 4; tick++) {
			int at = tick;
			helper.runAfterDelay(tick, () -> helper.assertTrue(chain.canRewind()
					&& HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.NONE,
					"a stall after the budget miss must keep a landing at tick " + at + ": "
							+ HistoryRuntime.checkpointRefusal(chain)));
		}
		helper.runAfterDelay(2 * STEP + 2 * DEPTH + STEP + 1, () -> helper.assertTrue(chain.landingAge() == DEPTH,
				"the retried successor must take over the landing: age " + chain.landingAge()));
		helper.runAfterDelay(2 * STEP + 4 * DEPTH + 4, () -> {
			int age = chain.landingAge();
			helper.assertTrue(age >= 2 * DEPTH && HistoryRuntime.rewindRefusal(chain) == HistoryRefusal.NONE
					&& (attempted ? samples.captures > 5 && samples.latest.state() == HistorySession.State.CLOSED
							: samples.captures == 5),
					"the landing must grow older while no sample can be taken: age " + age + ", captures "
							+ samples.captures);
			helper.succeed();
		});
	}

	// Another session rewinds the world past a budget miss of the chain. The miss belongs to the undone future: the
	// chain's earlier landing, kept by a stall, must not expire for it while the chain samples again.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "undone_miss")
	public static void aRewindOfAnotherSessionForgetsABudgetMissOfTheUndoneFuture(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ModConfigSpec.ConfigValue<Integer> limit = entityLimit(scene);
		int normal = limit.get();
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_undone_miss"), DEPTH, STEP));
		WholeWorldSession[] other = new WholeWorldSession[1];
		long[] mark = { -1L };
		// no samples from DEPTH to 2 * DEPTH: the landing at 2 * STEP gets its successor late
		helper.runAfterDelay(DEPTH, () -> crowd(helper, limit));
		helper.runAfterDelay(2 * DEPTH, () -> limit.set(normal));
		helper.runAfterDelay(2 * DEPTH + 1, () -> other[0] = scene.open("chain_undone_miss"));
		helper.runAfterDelay(2 * DEPTH + 2, () -> {
			mark[0] = runtime.worldClock();
			helper.assertTrue(chain.checkpoints() == 2 && chain.landingAge() == 2 * DEPTH + 1 - 2 * STEP,
					"fixture: the stalled landing and its late successor, age " + chain.landingAge());
			HistorySettings.setChainCapForTest(runtime.chainBytes() + 4L * IMAGE_BYTES);
			samples.size = Math.toIntExact(HistorySettings.chainMaxBytes() + 1L);
		});
		helper.runAfterDelay(2 * DEPTH + 3, () -> {
			helper.assertTrue(samples.capturedAt == runtime.worldClock()
					&& samples.latest.closeReason() == HistoryCloseReason.BUDGET,
					"fixture: the sample after the other mark must be over the budget");
			HistorySettings.setChainCapForTest(null);
			samples.size = IMAGE_BYTES;
			scene.rewind(other[0], RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2 * DEPTH + 4, () -> {
			scene.rewound();
			helper.assertTrue(runtime.worldClock() == mark[0] && chain.checkpoints() == 2,
					"fixture: the world must be back at the other mark with the chain's two earlier points");
		});
		helper.runAfterDelay(2 * DEPTH + 7, () -> {
			int age = chain.landingAge();
			helper.assertTrue(age == 2 * DEPTH && HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.NONE,
					"a budget miss of the undone future must not retire the landing: age " + age + ", "
							+ HistoryRuntime.checkpointRefusal(chain));
			helper.succeed();
		});
	}

	// Another session rewinds the world past a stall of the chain. The stall belongs to the undone future: it must not
	// keep a landing that the budget misses after the rewind retire at twice the depth.
	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "undone_stall")
	public static void aRewindOfAnotherSessionForgetsAStallOfTheUndoneFuture(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ModConfigSpec.ConfigValue<Integer> limit = entityLimit(scene);
		int normal = limit.get();
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_undone_stall"), DEPTH, STEP));
		WholeWorldSession[] other = new WholeWorldSession[1];
		int back = 4 * DEPTH + 1;
		helper.runAfterDelay(DEPTH + 1, () -> other[0] = scene.open("chain_undone_stall"));
		helper.runAfterDelay(DEPTH + 2, () -> crowd(helper, limit));
		helper.runAfterDelay(back, () -> {
			helper.assertTrue(chain.checkpoints() == 2 && chain.landingAge() == 3 * DEPTH,
					"fixture: the stall must keep the landing past twice the depth, age " + chain.landingAge());
			limit.set(normal);
			HistorySettings.setChainCapForTest(runtime.chainBytes() + IMAGE_BYTES);
			samples.size = Math.toIntExact(HistorySettings.chainMaxBytes() + 1L);
			scene.rewind(other[0], RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(back + 1, () -> {
			scene.rewound();
			helper.assertTrue(chain.checkpoints() == 2, "fixture: the chain's two earlier points must stay");
		});
		// back at the other mark every sample is over the budget: the landing just before it expires at twice the depth
		helper.runAfterDelay(back + 2 * DEPTH - STEP + 1, () -> helper.assertTrue(chain.canRewind()
				&& chain.landingAge() == 2 * DEPTH - 1, "the landing stays until twice the depth: age " + chain.landingAge()));
		helper.runAfterDelay(back + 2 * DEPTH - STEP + 2, () -> {
			helper.assertTrue(!chain.canRewind() && HistoryRuntime.checkpointRefusal(chain) == HistoryRefusal.BUDGET,
					"a stall of the undone future must not keep the landing: age " + chain.landingAge() + ", "
							+ HistoryRuntime.checkpointRefusal(chain));
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "oversized")
	public static void aNewOversizedCheckpointDoesNotDestroyAValidLanding(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_oversized"), DEPTH, STEP));
		limitAfter(scene, 4, chain);
		helper.runAfterDelay(DEPTH + STEP, () -> {
			helper.assertTrue(chain.canRewind(), "the chain starts with a valid landing");
			samples.size = Math.toIntExact(HistorySettings.chainMaxBytes() + 1L);
		});
		helper.runAfterDelay(DEPTH + STEP + 1, () -> {
			helper.assertTrue(samples.capturedAt == HistoryRuntime.of(scene.server).worldClock()
					&& samples.latest.state() == HistorySession.State.CLOSED, "the oversized candidate must be discarded");
			helper.assertTrue(chain.canRewind() && chain.landingAge() >= DEPTH && chain.checkpoints() >= 2
					&& chain.usage().bytes() <= HistorySettings.chainMaxBytes(), "the earlier pair must remain usable");
			samples.size = IMAGE_BYTES;
			rewindChain(scene, chain, samples);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "competition")
	public static void twoChainsRetainDeepLandingsUnderPressure(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		new Samples(scene, false);
		ChainSession first = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_a"), DEPTH, STEP));
		ChainSession second = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_b"), DEPTH, STEP));
		limitAfter(scene, 2, first, second);
		helper.runAfterDelay(DEPTH + 1, () -> {
			helper.assertTrue(HistoryRuntime.of(scene.server).chainBytes() <= HistorySettings.chainMaxBytes(),
					"the combined budget must hold");
			for (ChainSession chain : List.of(first, second)) {
				helper.assertTrue(chain.checkpoints() == 2 && chain.canRewind() && chain.landingAge() >= DEPTH,
						"both chains can afford a pair, lost the landing of " + chain.source());
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "landing_budget")
	public static void aLandingMustFitTheIndependentSessionBudget(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Samples samples = new Samples(scene, false);
		scene.afterTest(() -> HistorySettings.setMemoryCapForTest(null));
		ChainSession chain = open(scene, ChainRequest.of(JojoMod.resLoc("gametest_chain_landing_budget"), DEPTH, STEP)
				.withRange(WholeWorldRequest.Range.ALL_LOADED));
		BlockPos changed = scene.at(2, 2, 2);
		HistoryRefusal[] refusal = new HistoryRefusal[1];
		boolean[] blocked = new boolean[1];
		helper.runAfterDelay(DEPTH, () -> scene.level.setBlockAndUpdate(changed, Blocks.DIAMOND_BLOCK.defaultBlockState()));
		helper.runAfterDelay(DEPTH + 1, () -> {
			helper.assertTrue(chain.canRewind() && HistoryRuntime.rewindRefusal(chain) == HistoryRefusal.NONE,
					"the chain has an admissible deep landing");
			HistorySettings.setMemoryCapForTest(IMAGE_BYTES - 1L);
			HistoryRefusal early = HistoryRuntime.rewindRefusal(chain);
			HistorySettings.setMemoryCapForTest(null);
			helper.assertTrue(early == HistoryRefusal.BUDGET && chain.canRewind() && samples.applies == 0,
					"the admission check must name the budget without staging anything: " + early);
			helper.assertTrue(WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction staged = chain.prepareRewind(RewindRequest.EVERYTHING);
				boolean ready = staged.ready();
				HistorySettings.setMemoryCapForTest(IMAGE_BYTES - 1L);
				RewindTransaction denied = chain.prepareRewind(RewindRequest.EVERYTHING);
				refusal[0] = denied.refusal();
				blocked[0] = ready && !staged.run() && !denied.ready() && !denied.run();
			}), "the landing budget check must be queued");
		});
		helper.runAfterDelay(DEPTH + 2, () -> {
			helper.assertTrue(refusal[0] == HistoryRefusal.BUDGET && blocked[0] && samples.applies == 0
					&& scene.level.getBlockState(changed).is(Blocks.DIAMOND_BLOCK) && chain.canRewind()
					&& HistoryRuntime.of(scene.server).wholeWorldBytes() == 0L,
					"an unaffordable landing must be refused before applying anything, even after staging: " + refusal[0]);
			HistorySettings.setMemoryCapForTest(null);
			rewindChain(scene, chain, samples, () -> helper.assertTrue(scene.level.getBlockState(changed).isAir(),
					"after raising the cap the same change can be rewound"));
		});
	}
}
