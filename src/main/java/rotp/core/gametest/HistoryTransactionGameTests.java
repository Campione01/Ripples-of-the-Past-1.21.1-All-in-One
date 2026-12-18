package rotp.core.gametest;

import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Each rewind owns its batch. Exercise the real journal, including failures before it reaches the next entry. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HistoryTransactionGameTests {
	private static final String BATCH = "jojo_ripples_history_transaction_";

	private HistoryTransactionGameTests() {}

	@GameTest(template = "empty", batch = BATCH + "block_entity")
	public static void invalidBlockEntityRollsBackTheBlockWrite(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		BlockPos pos = scene.at(1, 2, 1);
		scene.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
		WholeWorldSessionImpl session = (WholeWorldSessionImpl) scene.open("transaction_block_entity");
		exercise(scene, session, () -> {
			scene.level.setBlockAndUpdate(pos, Blocks.GOLD_BLOCK.defaultBlockState());
			// A broken mark requests a block entity on stone. The block write runs before the rejected replacement.
			ChunkImage image = new ChunkImage();
			image.blockEntities.put(pos.asLong(), TagBytes.of(new CompoundTag()));
			session.levels.get(scene.level.dimension()).chunks.put(new ChunkPos(pos).toLong(), image);
		}, null, (rewind, outcome) -> {
			helper.assertTrue(outcome.fullyRestored() && rewind.summary().blockEntitiesSkipped() == 1,
					"a failed block entity replacement must fail the whole entry");
			helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.GOLD_BLOCK)
					&& session.usage().journalledBlocks() > 0, "the preceding block write and journal must be intact");
		});
	}

	@GameTest(template = "empty", batch = BATCH + "entity")
	public static void rejectedOrdinaryEntityRestoresTheLiveCopy(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Pig pig = pig(helper);
		WholeWorldSession session = scene.open("transaction_entity");
		int[] joins = rejectJoin(scene, pig.getUUID(), 1);
		exercise(scene, session, () -> pig.setCustomName(Component.literal("live")), null, (rewind, outcome) -> {
			Entity restored = scene.level.getEntity(pig.getUUID());
			helper.assertTrue(outcome.fullyRestored() && rewind.summary().entitiesReloaded() == 0
					&& joins[0] == 2 && restored instanceof Pig
					&& restored.hasCustomName(), "after a rejected join the original pig must return exactly once");
		});
	}

	@GameTest(template = "empty", batch = BATCH + "entity_inverse")
	public static void rejectedEntityInverseReportsPartialRecovery(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Pig pig = pig(helper);
		BlockPos placed = scene.at(3, 2, 2);
		WholeWorldSession session = scene.open("transaction_entity_inverse");
		int[] joins = rejectJoin(scene, pig.getUUID(), 2);
		exercise(scene, session, () -> {
			pig.setCustomName(Component.literal("live"));
			scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
		}, HistoryTransactionGameTests::failLater, (rewind, outcome) -> {
			helper.assertTrue(joins[0] == 2 && outcome.status() == AtomicRollbackJournal.Status.INVERSE_FAILED
					&& rewind.status() == RewindTransaction.Status.INVERSE_FAILED,
					"the rejection of the original pig must be visible to both callers");
			helper.assertTrue(scene.level.getBlockState(placed).is(Blocks.GOLD_BLOCK),
					"the independent block inverse must still run");
		});
	}

	private static Pig pig(GameTestHelper helper) {
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
		pig.setNoGravity(true);
		return pig;
	}

	private static int[] rejectJoin(WorldHistoryScene scene, UUID uuid, int attempt) {
		int[] joins = { 0 };
		Consumer<EntityJoinLevelEvent> listener = event -> {
			if (event.getEntity().getUUID().equals(uuid) && ++joins[0] == attempt) {
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, listener);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
		return joins;
	}

	@GameTest(template = "empty", batch = BATCH + "participant")
	public static void participantInverseIsArmedBeforeItsApply(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		int[] value = { 5 };
		int[] inverses = { 0 };
		register(scene, new Participant() {
			@Override
			public AtomicRollbackJournal.Entry prepareRestore(MinecraftServer server, HistorySession session,
					@Nullable CompoundTag marked, RewindRequest request) {
				int before = value[0];
				return AtomicRollbackJournal.entry("test.participant", () -> {
					value[0] = 0;
					failLater();
				}, () -> {
					value[0] = before;
					inverses[0]++;
				});
			}
		});
		exercise(scene, scene.open("transaction_participant"), () -> value[0] = 17, null, (rewind, outcome) -> {
			helper.assertTrue(outcome.fullyRestored() && rewind.status() == RewindTransaction.Status.ROLLED_BACK
					&& inverses[0] == 1 && value[0] == 17, "undo the throwing participant once, with its live value");
		});
	}

	@GameTest(template = "empty", batch = BATCH + "legacy")
	public static void throwingLegacyParticipantCannotClaimCleanRecovery(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		int[] writes = { 0 };
		register(scene, new Participant() {
			@Override
			public Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
					RewindRequest request) {
				writes[0]++;
				throw new IllegalStateException("Legacy participant failed before handing back its inverse");
			}
		});
		exercise(scene, scene.open("transaction_legacy"), () -> {}, null, (rewind, outcome) -> {
			helper.assertTrue(writes[0] == 1 && outcome.inverseFailures().size() == 1
					&& rewind.status() == RewindTransaction.Status.INVERSE_FAILED,
					"a legacy mutation without its inverse cannot promise an intact rollback");
		});
	}

	@GameTest(template = "empty", batch = BATCH + "player")
	public static void playerParticipantFailureRestoresLiveInventory(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
		int[] seen = { 0 };
		register(scene, new Participant() {
			@Override
			public void afterPlayerRestored(ServerPlayer restored, HistorySession session, RewindRequest request) {
				if (restored.getUUID().equals(player.getUUID()) && restored.getInventory().getItem(0).is(Items.DIAMOND)) {
					seen[0]++;
					failLater();
				}
			}
		});
		exercise(scene, scene.open("transaction_player"),
				() -> player.getInventory().setItem(0, new ItemStack(Items.COAL)), null, (rewind, outcome) -> {
					ServerPlayer current = scene.online(player.getUUID());
					helper.assertTrue(outcome.fullyRestored() && seen[0] == 1 && current != null
							&& current.getInventory().getItem(0).is(Items.COAL),
							"a failed player callback must restore the live inventory");
				});
	}

	private abstract static class Participant implements HistoryParticipant {
		@Override
		public ResourceLocation id() {
			return JojoMod.resLoc("gametest_history_transaction");
		}
	}

	private static void register(WorldHistoryScene scene, Participant participant) {
		HistoryParticipants.register(participant);
		scene.afterTest(() -> HistoryParticipants.unregister(participant.id()));
	}

	@GameTest(template = "empty", batch = BATCH + "pending")
	public static void corruptOfflineImageAbortsEveryPendingQueue(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		WholeWorldSessionImpl session = (WholeWorldSessionImpl) scene.open("transaction_pending");
		long cold = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 31)).toLong();
		UUID absent = UUID.randomUUID();
		UUID offline = UUID.randomUUID();
		BlockPos pos = scene.at(2, 2, 2);
		PendingStore store = PendingStore.global(scene.server);
		CompoundTag before = store.save(new CompoundTag(), scene.level.registryAccess());
		helper.assertTrue(LoadedChunks.find(scene.level, cold) == null && store.patch(cold) == null,
				"fixture needs an unused cold chunk");
		exercise(scene, session, () -> {
			scene.level.setBlockAndUpdate(pos, Blocks.GOLD_BLOCK.defaultBlockState());
			session.levels.get(scene.level.dimension()).unloadedChanged.add(cold);
			session.ledger.created.add(absent);
			session.players.put(offline, new EntityImage(TagBytes.ofRaw(new byte[0]), scene.level.dimension(), null, cold));
		}, null, (rewind, outcome) -> {
			helper.assertTrue(outcome.fullyRestored() && outcome.failure() instanceof UncheckedIOException
					&& rewind.summary().chunksPatchedLater() == 0, "reject the last, unreadable offline image");
			helper.assertTrue(before.equals(store.save(new CompoundTag(), scene.level.registryAccess()))
					&& session.ledger.created.contains(absent)
					&& session.levels.get(scene.level.dimension()).unloadedChanged.contains(cold)
					&& scene.level.getBlockState(pos).is(Blocks.GOLD_BLOCK),
					"no epoch, sequence, patch, tombstone, offline image or live write may leak from the failed rewind");
		});
	}

	@GameTest(template = "empty", batch = BATCH + "deferred")
	public static void rejectedDeferredMachineUndoesItsChunk(GameTestHelper helper) {
		var level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
		var chunk = level.getChunkAt(pos);
		level.setBlockAndUpdate(pos, Blocks.GOLD_BLOCK.defaultBlockState());
		ChunkPage page = new ChunkPage();
		page.put(ChunkPage.pack(pos, level.getMinBuildHeight()), Blocks.STONE.defaultBlockState());
		CompoundTag invalid = new CompoundTag();
		invalid.putInt("x", pos.getX());
		invalid.putInt("y", pos.getY());
		invalid.putInt("z", pos.getZ());
		ChunkImage image = new ChunkImage();
		image.blockEntities.put(pos.asLong(), TagBytes.of(invalid));
		ChunkPatch patch = ChunkPatch.of(1, UUID.randomUUID(), level.getMinBuildHeight(), page, image);
		try {
			patch.apply(level, chunk, null);
			helper.fail("A rejected deferred block entity was treated as published");
		}
		catch (IllegalStateException rejected) {
			helper.assertTrue(rejected.getMessage().contains("ROLLED_BACK") && chunk.getBlockState(pos).is(Blocks.GOLD_BLOCK),
					"The failed patch left part of its chunk written");
		}
		helper.succeed();
	}

	// A patch that failed as its chunk loaded left the chunk to play: a later load must not put the mark back over it.
	@GameTest(template = "empty", batch = BATCH + "failed_patch")
	public static void aFailedPatchIsNotReplayedOverLaterPlay(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos written = helper.absolutePos(new BlockPos(1, 2, 1));
		BlockPos machine = (written.getX() & 15) == 15 ? written.west() : written.east();
		LevelChunk chunk = level.getChunkAt(written);
		ChunkPos pos = chunk.getPos();
		BlockState before = level.getBlockState(written);
		level.setBlockAndUpdate(machine, Blocks.CHEST.defaultBlockState());
		ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(machine);
		chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
		CompoundTag markedChest = chest.saveWithFullMetadata(level.registryAccess());
		chest.clearContent();
		level.setBlockAndUpdate(machine, Blocks.DIRT.defaultBlockState());
		ChunkPage page = new ChunkPage();
		page.put(ChunkPage.pack(written, level.getMinBuildHeight()), Blocks.STONE.defaultBlockState());
		ChunkImage image = new ChunkImage();
		image.blockEntities.put(machine.asLong(), TagBytes.of(markedChest));
		PendingStore store = PendingStore.of(level);
		long sequence = store.nextSequence();
		helper.assertTrue(store.patch(pos.toLong()) == null, "Fixture: the chunk already has a patch");
		store.putPatch(pos.toLong(), ChunkPatch.of(sequence, UUID.randomUUID(), level.getMinBuildHeight(), page, image));
		try {
			// the chest the patch puts back has no block entity to replace: the patch fails as the chunk loads
			PendingWork.chunkLoaded(level, chunk, id -> null);
			helper.assertTrue(level.getBlockState(written) == before, "Fixture: the failed patch was not undone");
			Long stamp = chunk.getExistingDataOrNull(ModDataAttachmentTypes.HISTORY_PATCH_SEQ.get());
			helper.assertTrue(stamp != null && stamp == sequence && store.patch(pos.toLong()) != null,
					"the chunk does not carry the failed patch's stamp until its save takes the patch out: " + stamp);
			level.setBlockAndUpdate(written, Blocks.GOLD_BLOCK.defaultBlockState());
			level.setBlockAndUpdate(machine, Blocks.CHEST.defaultBlockState());
			PendingWork.chunkLoaded(level, chunk, id -> null);
			helper.assertTrue(level.getBlockState(written).is(Blocks.GOLD_BLOCK)
					&& ((ChestBlockEntity) level.getBlockEntity(machine)).isEmpty(),
					"the failed patch was replayed over what was built after it");
			helper.assertTrue(store.patch(pos.toLong()) == null, "the failed patch stayed queued");
		}
		finally {
			store.removePatch(pos.toLong());
			PendingStore.refreshFlags(level.getServer());
			chunk.removeData(ModDataAttachmentTypes.HISTORY_PATCH_SEQ);
			if (level.getBlockEntity(machine) instanceof ChestBlockEntity placed) {
				placed.clearContent();
			}
		}
		helper.succeed();
	}

	// A failed rewind puts back every rider of a vehicle it had replaced, also one it was not going to restore.
	@GameTest(template = "empty", batch = BATCH + "rider_undo")
	public static void aFailedRewindPutsItsRidersBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Minecart cart = cart(helper, new BlockPos(1, 2, 1));
		ServerPlayer player = rider(scene, cart);
		WholeWorldSession session = scene.open("transaction_rider_undo");
		AtomicRollbackJournal.Outcome[] outcome = new AtomicRollbackJournal.Outcome[1];
		helper.runAfterDelay(1, () -> cart.setCustomName(Component.literal("live")));
		helper.runAfterDelay(2, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING.leaving(player.getUUID()));
			outcome[0] = AtomicRollbackJournal.apply(List.of(rewind.asJournalEntry("test.history"),
					AtomicRollbackJournal.entry("test.later", HistoryTransactionGameTests::failLater, () -> {})));
		}));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(outcome[0] != null && outcome[0].fullyRestored(),
					"Fixture: the failed rewind was not taken back: " + (outcome[0] != null ? outcome[0].status() : null));
			Entity vehicle = player.getVehicle();
			helper.assertTrue(vehicle != null && vehicle.getUUID().equals(cart.getUUID()) && vehicle.hasCustomName(),
					"a failed rewind left the player off the cart it put back: " + vehicle);
			helper.succeed();
		});
	}

	// A player the rewind leaves as he is keeps his seat in a vehicle it puts back where it is; one it puts back
	// elsewhere goes without him.
	@GameTest(template = "empty", batch = BATCH + "rider", timeoutTicks = 40)
	public static void aRiderTheRewindLeavesKeepsHisSeatInPlace(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Minecart still = cart(helper, new BlockPos(1, 2, 1));
		Minecart moved = cart(helper, new BlockPos(0, 2, 3));
		ServerPlayer seated = rider(scene, still);
		ServerPlayer carried = rider(scene, moved);
		WholeWorldSession session = scene.open("transaction_rider");
		helper.runAfterDelay(1, () -> {
			still.setCustomName(Component.literal("live"));
			moved.setPos(moved.getX() + 3, moved.getY(), moved.getZ());
		});
		helper.runAfterDelay(2, () -> scene.rewind(session,
				RewindRequest.EVERYTHING.leaving(seated.getUUID(), carried.getUUID())));
		helper.runAfterDelay(3, () -> {
			// In a full run the whole-world rewind also reloads entities other tests left in loaded chunks.
			helper.assertTrue(scene.rewound().entitiesReloaded() >= 2, "Fixture: the rewind did not replace both carts");
			Entity vehicle = seated.getVehicle();
			helper.assertTrue(vehicle != null && vehicle.getUUID().equals(still.getUUID()) && !vehicle.hasCustomName(),
					"the rewind left the player off the cart it put back in place: " + vehicle);
			helper.assertTrue(carried.getVehicle() == null,
					"a player the rewind leaves went along with a cart it put back elsewhere");
			helper.succeed();
		});
	}

	private static Minecart cart(GameTestHelper helper, BlockPos pos) {
		Minecart cart = helper.spawn(EntityType.MINECART, pos);
		cart.setNoGravity(true);
		return cart;
	}

	private static ServerPlayer rider(WorldHistoryScene scene, Minecart cart) {
		ServerPlayer player = scene.player(cart.getX() - scene.at(0, 0, 0).getX(), 2.0,
				cart.getZ() - scene.at(0, 0, 0).getZ());
		scene.helper.assertTrue(player.startRiding(cart, true), "Fixture: the player did not get in");
		return player;
	}

	private static void failLater() {
		throw new IllegalStateException("Injected history transaction failure");
	}

	private static void exercise(WorldHistoryScene scene, WholeWorldSession session, Runnable change,
			@Nullable Runnable later, BiConsumer<RewindTransaction, AtomicRollbackJournal.Outcome> check) {
		GameTestHelper helper = scene.helper;
		RewindTransaction[] rewind = new RewindTransaction[1];
		AtomicRollbackJournal.Outcome[] outcome = new AtomicRollbackJournal.Outcome[1];
		helper.runAfterDelay(1, change);
		helper.runAfterDelay(2, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			rewind[0] = session.prepareRewind(RewindRequest.EVERYTHING);
			var entry = rewind[0].asJournalEntry("test.history");
			outcome[0] = AtomicRollbackJournal.apply(later == null ? List.of(entry)
					: List.of(entry, AtomicRollbackJournal.entry("test.later", later, () -> {})));
			if (outcome[0].applied()) {
				// Keep the fixture isolated even if the expected failure was swallowed.
				entry.inverse().run();
			}
			rewind[0].commit();
		}));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(outcome[0] != null && !outcome[0].applied() && !rewind[0].applied()
					&& !rewind[0].committed(), "the failing journal must reject a later commit");
			check.accept(rewind[0], outcome[0]);
			helper.succeed();
		});
	}
}
