package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import rotp.core.api.history.BlockEntityRecord;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RangedMarkRequest;
import rotp.core.api.history.RangedMarkSession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service beyond what is in memory at a rewind: world saved data, the parts of the world that are
 * not loaded (a chunk, the entities stored with it, a player who is offline) and the store that keeps what they are
 * owed, the caps, the range of a rewind, and the ranged mark session.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryDataGameTests {
	private static final String BATCH = "jojo_ripples_world_history_";
	private static final String REFETCHED = "jojo_ripples_gametest_history_refetched";
	private static final String HELD = "jojo_ripples_gametest_history_held";
	private static final String KEPT = "jojo_ripples_gametest_history_kept";
	private static final String LATE = "jojo_ripples_gametest_history_late";

	private WorldHistoryDataGameTests() {}

	/** A mod's world saved data, as small as it gets. */
	private static final class Counter extends SavedData {
		private static final SavedData.Factory<Counter> FACTORY = new SavedData.Factory<>(Counter::new, Counter::load);
		int value;

		static Counter fetch(ServerLevel level, String name) {
			return level.getDataStorage().computeIfAbsent(FACTORY, name);
		}

		void set(int to) {
			value = to;
			setDirty();
		}

		private static Counter load(CompoundTag tag, HolderLookup.Provider registries) {
			Counter counter = new Counter();
			counter.value = tag.getInt("value");
			return counter;
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			tag.putInt("value", value);
			return tag;
		}
	}

	// A mod that fetches its saved data each time it uses it gets the mark's data at its next fetch. A mod that holds
	// the object it once fetched would go on with an object nobody saves: its data is left alone and reported.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "saved_data")
	public static void worldSavedDataGoesBackWhereItsModFetchesIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		Counter refetched = Counter.fetch(level, REFETCHED);
		refetched.set(1);
		Counter held = Counter.fetch(level, HELD);
		held.set(1);
		Counter.fetch(level, KEPT).set(1);
		WholeWorldSession session = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_saved_data"), null)
				.keepSavedData(KEPT));

		helper.runAfterDelay(1, () -> {
			Counter.fetch(level, REFETCHED).set(2);
			held.set(7);
			Counter.fetch(level, KEPT).set(2);
			Counter.fetch(level, LATE).set(5);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			Counter now = Counter.fetch(level, REFETCHED);
			helper.assertTrue(now != refetched && now.value == 1,
					"data its mod fetches again is a new object with the mark's value: " + now.value);
			helper.assertTrue(Counter.fetch(level, LATE).value == 0,
					"data created after the mark is as its mod creates it: " + Counter.fetch(level, LATE).value);
			helper.assertTrue(Counter.fetch(level, HELD) == held && held.value == 7,
					"data its mod holds without fetching it keeps its object and its value");
			helper.assertTrue(summary.savedDataSkipped().stream().anyMatch(skipped -> skipped.contains(HELD)),
					"and is reported as left: " + summary.savedDataSkipped());
			helper.assertTrue(Counter.fetch(level, KEPT).value == 2, "data the session was told to keep is not rewound");
			helper.assertTrue(summary.savedDataRestored() >= 2, "two saved data were put back: " + summary.savedDataRestored());

			// the replaced object is changed after all: its mod holds it
			refetched.set(99);
			helper.assertTrue(Counter.fetch(level, REFETCHED) == refetched,
					"a replaced object that is still changed is given back to the storage, so that it is saved");
			helper.assertTrue(HistoryRuntime.of(scene.server).isHeldSavedData(REFETCHED),
					"and its name is left alone from then on");
			helper.succeed();
		});
	}

	// The ranged mark session: the first state of every block that changes in its square, put back in one step with the
	// sampled block entities. Entities are its add-on's business.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "ranged")
	public static void aRangedMarkSessionPutsItsBlocksBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(1);
		BlockPos stone = scene.at(1, 1, 1);
		BlockPos empty = scene.at(2, 1, 1);
		BlockPos chest = scene.at(1, 1, 3);
		level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		OpenResult<RangedMarkSession> opened = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_ranged"), null, new ChunkPos(stone), 1, 64, true));
		helper.assertTrue(opened.opened(), "the ranged session opens: " + opened.refusal());
		RangedMarkSession session = opened.session();
		scene.track(session);
		helper.assertTrue(session.state() == HistorySession.State.OPEN && session.markGameTime() == level.getGameTime(),
				"a ranged session's mark is the moment it opens");
		helper.assertTrue(session.covers(stone) && !session.covers(stone.offset(64, 0, 0)),
				"it covers its square of chunks and nothing else");

		level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(stone, Blocks.DIRT.defaultBlockState());
		level.setBlockAndUpdate(empty, Blocks.GOLD_BLOCK.defaultBlockState());
		level.destroyBlock(chest, true);
		helper.assertTrue(session.changedBlocks().size() == 3, "three blocks changed, each journalled once: "
				+ session.changedBlocks());
		helper.assertTrue(session.changedBlocks().stream().anyMatch(record -> record.pos().equals(stone)
				&& record.stateAtMark().is(Blocks.STONE)), "with the state it had at the mark, not a later one");

		BlockRestore restore = session.prepareRestore(level);
		helper.assertTrue(restore.ready() && restore.unloaded().isEmpty(), "every journalled chunk is loaded");
		helper.assertTrue(AtomicRollbackJournal.apply(List.of(restore.asJournalEntry("gametest.ranged"))).applied(),
				"the restore applies");
		restore.commit();
		helper.assertTrue(level.getBlockState(stone).is(Blocks.STONE) && level.getBlockState(empty).isAir()
				&& level.getBlockState(chest).is(Blocks.CHEST), "the three blocks are the mark's again");
		ItemStack diamonds = ((ChestBlockEntity) level.getBlockEntity(chest)).getItem(0);
		helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5, "the chest holds its diamonds: " + diamonds);
		helper.assertTrue(restore.blocks() == 3 && restore.blockEntities() == 1,
				"three blocks and one block entity: " + restore.blocks() + ", " + restore.blockEntities());
		helper.assertTrue(session.changedBlocks().isEmpty(), "after its restore the journal starts from the mark");

		// its block cap closes it at the tick's end. The three blocks stand in a column: the session covers one chunk,
		// and blocks side by side lie in two chunks where the test grid puts the cell on a chunk's edge
		OpenResult<RangedMarkSession> small = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_ranged_small"), null, new ChunkPos(stone), 0, 2, false));
		scene.track(small.session());
		level.setBlockAndUpdate(scene.at(1, 3, 1), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(scene.at(1, 4, 1), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(scene.at(1, 5, 1), Blocks.STONE.defaultBlockState());
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(small.session().state() == HistorySession.State.CLOSED
					&& small.session().closeReason() == HistoryCloseReason.BUDGET,
					"a ranged session over its block cap is closed: " + small.session().closeReason());
			helper.succeed();
		});
	}

	// A ranged session's cap counts the blocks of its own chunks and no others. The scene stands on the edge of the
	// session's one chunk whatever cell the test grid gives it: blocks side by side across that edge are in two chunks.
	// (The cap check of the test above once placed its three blocks side by side, and failed wherever the grid put its
	// cell 13 or 14 blocks into a chunk: fewer than three of them were the session's.)
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "ranged_edge")
	public static void aRangedSessionsCapCountsOnlyTheBlocksOfItsOwnChunks(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		ChunkPos chunk = new ChunkPos(scene.at(1, 3, 1));
		BlockPos edge = new BlockPos(chunk.getMaxBlockX(), scene.at(1, 3, 1).getY(), scene.at(1, 3, 1).getZ());
		List<BlockPos> used = List.of(edge, edge.east(), edge.east(2), edge.above(), edge.above(2));
		scene.afterTest(() -> used.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS)));
		RangedMarkSession session = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_ranged_edge"), null, chunk, 0, 2, false)).session();
		scene.track(session);
		helper.assertTrue(session.covers(edge) && !session.covers(edge.east()), "Fixture: the edge of the session's chunk");

		// three blocks side by side: one is the session's, two lie in the next chunk
		level.setBlockAndUpdate(edge, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(edge.east(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(edge.east(2), Blocks.STONE.defaultBlockState());
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(session.state() == HistorySession.State.OPEN && session.changedBlocks().size() == 1,
					"blocks of the next chunk do not count against the cap: " + session.changedBlocks().size() + ", "
							+ session.closeReason());
			// two more of its own: three, over its cap of two
			level.setBlockAndUpdate(edge.above(), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(edge.above(2), Blocks.STONE.defaultBlockState());
		});
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(session.state() == HistorySession.State.CLOSED
					&& session.closeReason() == HistoryCloseReason.BUDGET, "three of its own close it: " + session.closeReason());
			helper.succeed();
		});
	}

	// For an add-on with a block history of its own: a silent write changes the block and nothing else (a container
	// drops nothing, what stands on a removed block does not break into an item), and a ranged session tells which
	// blocks and which block entities changed since its mark, whatever changed them.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "silent")
	public static void silentWritesDropNothingAndTheSessionTellsWhatChanged(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(1);
		BlockPos chest = scene.at(1, 1, 1);
		BlockPos support = scene.at(3, 1, 1);
		BlockPos torch = support.above();
		BlockPos barrel = scene.at(1, 1, 3);
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(torch, Blocks.TORCH.defaultBlockState());
		level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
		RangedMarkSession session = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_silent"), null, new ChunkPos(chest), 1, 64, true)).session();
		scene.track(session);

		// a change no block event is posted for, and a container filled without any block change
		level.setBlock(support.east(), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		((BarrelBlockEntity) level.getBlockEntity(barrel)).setItem(4, new ItemStack(Items.IRON_INGOT, 9));
		helper.assertTrue(session.changedBlocks().size() == 1
				&& session.changedBlocks().get(0).pos().equals(support.east())
				&& session.changedBlocks().get(0).stateAtMark().isAir(),
				"the session journals a block change that posts no event: " + session.changedBlocks());
		List<BlockEntityRecord> changed = session.changedBlockEntities(level);
		helper.assertTrue(changed.size() == 1 && changed.get(0).pos().equals(barrel)
				&& !changed.get(0).dataAtMark().toString().contains("iron_ingot"),
				"and names the container whose contents changed, with what it held at the mark: " + changed);
		CompoundTag chestAtMark = session.blockEntityAtMark(chest);
		helper.assertTrue(chestAtMark != null && chestAtMark.toString().contains("minecraft:diamond")
				&& session.blockEntityAtMark(support) == null, "it holds each block entity's data at the mark");

		helper.assertTrue(SilentBlocks.set(level, chest, Blocks.AIR.defaultBlockState())
				&& SilentBlocks.set(level, support, Blocks.AIR.defaultBlockState()),
				"a silent write changes the block");
		helper.assertTrue(level.getBlockState(chest).isAir() && level.getBlockEntity(chest) == null,
				"the chest and its block entity are gone");
		helper.assertTrue(level.getBlockState(torch).is(Blocks.TORCH), "what stood on the removed block is not broken");
		helper.assertTrue(scene.itemsAround() == 0, "and nothing dropped: " + scene.itemsAround());
		helper.assertTrue(!SilentBlocks.set(level, chest, Blocks.AIR.defaultBlockState()), "a write that changes nothing says so");

		helper.assertTrue(SilentBlocks.set(level, chest, Blocks.CHEST.defaultBlockState())
				&& SilentBlocks.loadBlockEntity(level, chest, chestAtMark), "the chest is put back with its saved data");
		ItemStack diamonds = ((ChestBlockEntity) level.getBlockEntity(chest)).getItem(0);
		helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5, "it holds its diamonds: " + diamonds);
		SilentBlocks.set(level, torch, Blocks.AIR.defaultBlockState());
		SilentBlocks.wake(level, List.of(chest, support, torch));
		helper.assertTrue(session.changedBlocks().size() == 4,
				"the session journalled the silent writes as any other change: " + session.changedBlocks().size());
		helper.succeed();
	}

	// A block entity that asks the level for its own place as it is taken away gets a new one made there while the old
	// block still stands. That one goes too, and what the new block holds is its own.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "silent_own_place")
	public static void aSilentWriteLeavesNothingOfTheOldBlockBehind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos cleared = scene.at(1, 1, 1);
		BlockPos replaced = scene.at(3, 1, 1);
		BlockState barrel = Blocks.BARREL.defaultBlockState();
		for (BlockPos pos : List.of(cleared, replaced)) {
			level.setBlockAndUpdate(pos, barrel);
			level.setBlockEntity(new BarrelBlockEntity(pos, barrel) {
				@Override
				public void setRemoved() {
					super.setRemoved();
					level.getBlockEntity(worldPosition);
				}
			});
		}

		helper.assertTrue(SilentBlocks.set(level, cleared, Blocks.AIR.defaultBlockState())
				&& SilentBlocks.set(level, replaced, Blocks.CHEST.defaultBlockState()), "a silent write changes the block");
		// the level would make one where the chunk has none
		BlockEntity left = level.getChunkAt(cleared).getBlockEntities().get(cleared);
		BlockEntity own = level.getChunkAt(replaced).getBlockEntities().get(replaced);
		helper.assertTrue(left == null, "the barrel is gone, and this is left where it stood: " + left);
		helper.assertTrue(own instanceof ChestBlockEntity && !own.isRemoved(), "the chest does not hold its own: " + own);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "shared_images")
	public static void twoMarksShareImagesAndReleaseTheirOwnReferences(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		ServerLevel level = scene.level;
		String firstName = "jojo_ripples_history_test_first";
		String secondName = "jojo_ripples_history_test_second";
		Counter.fetch(level, firstName).set(321);
		Counter.fetch(level, secondName).set(321);
		// Any change of its chunk since the mark keeps the sample, even grass that dies under a neighbour's block.
		ChunkPos own = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 39));
		new GameTestChunkTickets(helper).holdChunk(own);
		BlockPos pos = own.getBlockAt(8, scene.at(0, 2, 0).getY(), 8);
		scene.afterTest(() -> clearFarPlace(level, own, pos));
		level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
		BarrelBlockEntity barrel = (BarrelBlockEntity) level.getBlockEntity(pos);
		barrel.setItem(0, new ItemStack(Items.GOLD_INGOT, 3));
		WholeWorldSessionImpl first = (WholeWorldSessionImpl) scene.open("shared_one");
		WholeWorldSessionImpl second = (WholeWorldSessionImpl) scene.open("shared_two");
		helper.runAfterDelay(1, () -> {
			var a = first.levels.get(level.dimension());
			var b = second.levels.get(level.dimension());
			var chunk = level.getChunkAt(pos);
			long key = chunk.getPos().toLong();
			helper.assertTrue(a.savedData.get(firstName).data() == b.savedData.get(firstName).data()
					&& a.savedData.get(firstName).data() == a.savedData.get(secondName).data()
					&& a.chunks.get(key).blockEntities.get(pos.asLong()) == b.chunks.get(key).blockEntities.get(pos.asLong()),
					"identical saved and block entity images must share storage within and across marks");
			helper.assertTrue(runtime.wholeWorldBytes() < first.usage().bytes() + second.usage().bytes(),
					"the budget must count the union");
			first.chunkUnloaded(level, chunk);
			helper.assertTrue(!a.chunks.containsKey(key) && b.chunks.containsKey(key), "only one sample was unloaded");
			first.chunkLoaded(level, chunk);
			helper.assertTrue(a.chunks.get(key).blockEntities.get(pos.asLong()) == b.chunks.get(key).blockEntities.get(pos.asLong()),
					"the remaining owner must keep the canonical image alive");
			first.close();
			first.close();
			helper.assertTrue(runtime.wholeWorldBytes() == second.usage().bytes(), "one mark remains");
			barrel.clearContent();
			scene.rewind(second, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(level.getBlockEntity(pos) instanceof BarrelBlockEntity back
					&& back.getItem(0).is(Items.GOLD_INGOT) && back.getItem(0).getCount() == 3,
					"the surviving mark must still restore the barrel");
			second.close();
			helper.assertTrue(runtime.wholeWorldBytes() == 0, "all image references must be released");
			helper.succeed();
		});
	}

	// The memory cap: a session that goes over it stops recording at once and is closed at the tick's end, with what it
	// held freed; and no new session opens while the cap is reached.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "budget")
	public static void aSessionOverTheMemoryCapIsClosed(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(1);
		WholeWorldSession session = scene.open("budget");
		scene.afterTest(() -> HistorySettings.setMemoryCapForTest(null));

		helper.runAfterDelay(1, () -> {
			long held = session.usage().bytes();
			helper.assertTrue(held > 0L, "an open session holds its mark");
			// room for two more journalled blocks
			HistorySettings.setMemoryCapForTest(held + 40L);
			for (int x = 0; x < 4; x++) {
				scene.level.setBlockAndUpdate(scene.at(x, 3, 1), Blocks.STONE.defaultBlockState());
			}
			helper.assertTrue(session.state() == HistorySession.State.OPEN && session.usage().journalledBlocks() == 3,
					"over the cap it records nothing more, and it is not closed in the middle of a block change: "
							+ session.usage().journalledBlocks());
		});
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(session.state() == HistorySession.State.CLOSED
					&& session.closeReason() == HistoryCloseReason.BUDGET && session.usage().bytes() == 0L,
					"it was closed at the tick's end and holds nothing: " + session.closeReason());
			helper.assertTrue(HistoryRuntime.of(scene.server).wholeWorldBytes() == 0L, "closed mark still billed");
			HistorySettings.setMemoryCapForTest(0L);
			helper.assertTrue(!WorldHistory.openWholeWorld(scene.server,
					WholeWorldRequest.of(JojoMod.resLoc("gametest_budget_second"), null)).opened(),
					"no session opens while the cap is reached");
			HistorySettings.setMemoryCapForTest(null);
			helper.succeed();
		});
	}

	// A chunk that is not loaded at the rewind gets a patch that is saved with the world and applied when the chunk
	// loads; an entity stored with it in a later state is replaced, and its stale copy does not come back.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "unloaded")
	public static void anUnloadedChunkIsPatchedWhenItLoads(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 20));
		tickets.holdChunk(chunk);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		BlockPos stone = chunk.getBlockAt(4, y, 4);
		BlockPos chest = chunk.getBlockAt(6, y, 4);
		BlockPos exemptReplacement = chunk.getBlockAt(8, y, 4);
		BlockPos exemptContents = chunk.getBlockAt(10, y, 4);
		scene.afterTest(() -> clearFarPlace(level, chunk, stone, chest, exemptReplacement, exemptContents));
		level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		level.setBlockAndUpdate(exemptReplacement, Blocks.CHEST.defaultBlockState());
		level.setBlockAndUpdate(exemptContents, Blocks.BARREL.defaultBlockState());
		// a marker never ticks, so it is stored with its chunk exactly as it was at the mark
		Marker kept = EntityType.MARKER.create(level);
		kept.setPos(chunk.getBlockAt(4, y + 2, 8).getBottomCenter());
		level.addFreshEntity(kept);
		Pig pig = EntityType.PIG.create(level);
		pig.setPos(chunk.getBlockAt(8, y + 2, 8).getBottomCenter());
		pig.setNoGravity(true);
		pig.setNoAi(true);
		pig.setPersistenceRequired();
		level.addFreshEntity(pig);
		UUID pigId = pig.getUUID();
		UUID keptId = kept.getUUID();
		UUID[] lateId = new UUID[1];
		WholeWorldSession session = scene.open("unloaded");
		scene.exemptBlocksAtMark(session, exemptReplacement, exemptContents);

		helper.runAfterDelay(1, () -> {
			level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
			((ChestBlockEntity) level.getBlockEntity(chest)).removeItem(0, 5);
			level.setBlockAndUpdate(exemptReplacement, Blocks.BARREL.defaultBlockState());
			((BarrelBlockEntity) level.getBlockEntity(exemptReplacement)).setItem(0, new ItemStack(Items.COPPER_INGOT, 7));
			((BarrelBlockEntity) level.getBlockEntity(exemptContents)).setItem(0, new ItemStack(Items.IRON_INGOT, 3));
			pig.setCustomName(Component.literal("after"));
			lateId[0] = stand(level, chunk.getBlockAt(10, y + 2, 8)).getUUID();
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && !inMemory(level, pigId), 300,
					"the far chunk and its entities unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING.respectingTimeImmunities());
						helper.runAfterDelay(1, () -> afterRewindOfUnloadedChunk(scene, tickets, chunk, stone, chest, pigId,
								keptId, lateId[0], exemptReplacement, exemptContents));
					});
		});
	}

	private static void afterRewindOfUnloadedChunk(WorldHistoryScene scene, GameTestChunkTickets tickets, ChunkPos chunk,
			BlockPos stone, BlockPos chest, UUID pigId, UUID keptId, UUID lateId,
			BlockPos exemptReplacement, BlockPos exemptContents) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		RewindSummary summary = scene.rewound();
		helper.assertTrue(summary.chunksPatchedLater() == 1, "the unloaded chunk got a patch: " + summary.chunksPatchedLater());
		PendingStore store = PendingStore.existing(level);
		helper.assertTrue(store != null && store.patch(chunk.toLong()) != null && PendingStore.anyPatch,
				"which waits in the level's pending store");
		helper.assertTrue(store.patch(chunk.toLong()).blocks() == 1, "only the ordinary block belongs in the pending patch");
		helper.assertTrue(summary.entitiesReturned() >= 1, "the pig stored as it became is created from the mark");
		PendingStore global = PendingStore.existingGlobal(scene.server);
		helper.assertTrue(global != null && global.hasTombstone(pigId) && global.hasTombstone(lateId)
				&& !global.hasTombstone(keptId),
				"the stored copies of the changed pig and of the later stand must not come back; the unchanged stand's may");
		helper.assertTrue(LoadedChunks.find(level, chunk.toLong()) == null, "the rewind loaded no chunk");

		tickets.holdChunk(chunk);
		helper.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "the patch was applied as the chunk loaded: the stone");
		ItemStack diamonds = ((ChestBlockEntity) level.getBlockEntity(chest)).getItem(0);
		helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5, "and the chest's contents: " + diamonds);
		helper.assertTrue(level.getBlockEntity(exemptReplacement) instanceof BarrelBlockEntity barrel
						&& barrel.getItem(0).is(Items.COPPER_INGOT) && barrel.getItem(0).getCount() == 7,
				"the patch did not replace the exempt block or its data");
		helper.assertTrue(level.getBlockEntity(exemptContents) instanceof BarrelBlockEntity barrel
						&& barrel.getItem(0).is(Items.IRON_INGOT) && barrel.getItem(0).getCount() == 3,
				"the patch did not replace the data at an exempt position");
		LevelChunk loaded = level.getChunk(chunk.x, chunk.z);
		helper.assertTrue(loaded.getData(ModDataAttachmentTypes.HISTORY_PATCH_SEQ) >= store.patch(chunk.toLong()).sequence,
				"the chunk carries the patch's number, so it is not applied to it twice");
		scene.when(() -> level.getEntity(keptId) != null, 200, "the far chunk's stored entities load", () -> {
			Entity pigNow = level.getEntity(pigId);
			helper.assertTrue(pigNow != null && !pigNow.hasCustomName(), "the pig is the mark's, not the stored copy");
			helper.assertTrue(level.getEntity(lateId) == null, "the stand created after the mark did not come back");
			helper.assertTrue(!global.hasTombstone(pigId) && !global.hasTombstone(lateId),
					"each stale copy was stopped once and is settled");
			helper.succeed();
		});
	}

	// Rewinds that keep leaving stale copies in chunks nobody visits again: the index of those copies stops at its cap,
	// an entity past it is admitted only when it is already waited for, and the full index is saved and read as it was.
	@GameTest(template = "empty", batch = BATCH + "tombstone_cap")
	public static void theStaleCopyIndexStopsAtItsCap(GameTestHelper helper) {
		HolderLookup.Provider registries = helper.getLevel().registryAccess();
		PendingStore store = new PendingStore();
		PendingStore.tombstoneCapForTests(1000);
		try {
			UUID first = null;
			for (int rewind = 0; rewind < 100; rewind++) {
				Predicate<UUID> admit = PendingStore.tombstoneAdmission(store);
				PendingStore.Publication publication = store.preparePublication();
				publication.reserveEpoch();
				for (int copy = 0; copy < 100; copy++) {
					UUID uuid = UUID.randomUUID();
					first = first != null ? first : uuid;
					if (admit.test(uuid)) {
						publication.tombstone(uuid);
					}
				}
				publication.publish();
			}
			helper.assertTrue(store.tombstoneCount() == 1000, "10,000 unread copies grew the index to " + store.tombstoneCount());
			helper.assertTrue(PendingStore.tombstoneAdmission(store).test(first)
					&& !PendingStore.tombstoneAdmission(store).test(UUID.randomUUID()),
					"a full index still admits a copy it waits for, and no other");
			CompoundTag saved = store.save(new CompoundTag(), registries);
			PendingStore read = PendingStore.load(saved, registries);
			helper.assertTrue(read.tombstoneCount() == store.tombstoneCount()
							&& read.save(new CompoundTag(), registries).equals(saved),
					"the full index is not read back as it was saved: " + read.tombstoneCount());
		}
		finally {
			PendingStore.tombstoneCapForTests(null);
		}
		helper.succeed();
	}

	// With no room left in the index, a rewind leaves an entity it cannot see as it is instead of recreating it: its
	// stored copy loads as the only one, next to the changed entity the index still had room for.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "tombstone_full")
	public static void aFullStaleCopyIndexLeavesUnseenEntitiesAsTheyAre(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 28));
		tickets.holdChunk(chunk);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		scene.afterTest(() -> {
			PendingStore.tombstoneCapForTests(null);
			clearFarPlace(level, chunk);
		});
		Marker kept = EntityType.MARKER.create(level);
		kept.setPos(chunk.getBlockAt(4, y + 2, 8).getBottomCenter());
		level.addFreshEntity(kept);
		UUID keptId = kept.getUUID();
		Pig pig = pig(level, chunk.getBlockAt(8, y + 2, 8));
		UUID pigId = pig.getUUID();
		UUID[] lateId = new UUID[1];
		WholeWorldSession session = scene.open("tombstone_full");

		helper.runAfterDelay(1, () -> {
			pig.setCustomName(Component.literal("after"));
			lateId[0] = stand(level, chunk.getBlockAt(10, y + 2, 8)).getUUID();
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && !inMemory(level, pigId), 300,
					"the far chunk and its entities unload", () -> {
						PendingStore before = PendingStore.existingGlobal(scene.server);
						int cap = (before != null ? before.tombstoneCount() : 0) + 1;
						PendingStore.tombstoneCapForTests(cap);
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> {
							RewindSummary summary = scene.rewound();
							PendingStore global = PendingStore.existingGlobal(scene.server);
							helper.assertTrue(global != null && global.tombstoneCount() <= cap && global.hasTombstone(pigId)
											&& !global.hasTombstone(lateId[0]) && summary.entitiesLeft() >= 1,
									"the index took the changed pig and left the later stand: " + summary);
							tickets.holdChunk(chunk);
							scene.when(() -> level.getEntity(keptId) != null, 200, "the far chunk's stored entities load", () -> {
								Entity pigNow = level.getEntity(pigId);
								helper.assertTrue(pigNow != null && !pigNow.hasCustomName(), "the pig is the mark's");
								helper.assertTrue(level.getEntity(lateId[0]) != null,
										"the stand the rewind left alone is still there, once");
								helper.succeed();
							});
						});
					});
		});
	}

	// Two rewinds while a stale copy of a pig waits in a chunk nobody visits: the pig the second one makes carries a newer
	// number than the record the first one left. It is not that copy, and the copy is still stopped.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "tombstone_renewed")
	public static void aPigMadeAgainIsNotTakenForItsOwnStaleCopy(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 34));
		tickets.holdChunk(chunk);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		scene.afterTest(() -> clearFarPlace(level, chunk));
		Marker kept = EntityType.MARKER.create(level);
		kept.setPos(chunk.getBlockAt(4, y + 2, 8).getBottomCenter());
		level.addFreshEntity(kept);
		UUID keptId = kept.getUUID();
		Pig pig = pig(level, scene.at(1, 2, 1));
		UUID pigId = pig.getUUID();
		WholeWorldSession session = scene.open("tombstone_renewed");

		helper.runAfterDelay(1, () -> {
			pig.setPos(chunk.getBlockAt(8, y + 2, 8).getBottomCenter());
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && !inMemory(level, pigId), 300,
					"the far chunk and the pig in it unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> {
							scene.rewound();
							helper.assertTrue(PendingStore.existingGlobal(scene.server).hasTombstone(pigId)
									&& level.getEntity(pigId) != null, "Fixture: the pig is back and its stored copy is recorded");
							level.getEntity(pigId).setCustomName(Component.literal("after"));
							scene.rewind(session, RewindRequest.EVERYTHING);
						});
						helper.runAfterDelay(2, () -> {
							scene.rewound();
							Entity pigNow = level.getEntity(pigId);
							helper.assertTrue(pigNow != null && !pigNow.hasCustomName()
									&& !PendingWork.isStaleCopy(scene.server, pigNow), "the pig made last is taken for its own stale copy");
							tickets.holdChunk(chunk);
							scene.when(() -> level.getEntity(keptId) != null, 200, "the far chunk's stored entities load", () -> {
								helper.assertTrue(level.getEntity(pigId) == pigNow
										&& !PendingStore.existingGlobal(scene.server).hasTombstone(pigId),
										"the stored copy was not stopped as its chunk loaded");
								helper.succeed();
							});
						});
					});
		});
	}

	// A server restart between a committed rewind and the day a patched chunk loads: the store is saved with the world
	// and read again when its level comes up. What was read still does all of it: the patch, the stale copy that must
	// not come back, and the offline player's data.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "pending_restart")
	public static void whatWaitsInThePendingStoreIsReadAgainAndStillApplied(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 24));
		tickets.holdChunk(chunk);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		BlockPos stone = chunk.getBlockAt(4, y, 4);
		BlockPos chest = chunk.getBlockAt(6, y, 4);
		scene.afterTest(() -> clearFarPlace(level, chunk, stone, chest));
		level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		// a marker never ticks: it comes back from its chunk's stored entities only, which tells when those have loaded
		Marker kept = EntityType.MARKER.create(level);
		kept.setPos(chunk.getBlockAt(4, y + 2, 8).getBottomCenter());
		level.addFreshEntity(kept);
		UUID keptId = kept.getUUID();
		Pig pig = pig(level, chunk.getBlockAt(8, y + 2, 8));
		UUID pigId = pig.getUUID();
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		GameProfile profile = player.getGameProfile();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("pending_restart");

		helper.runAfterDelay(1, () -> {
			level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
			((ChestBlockEntity) level.getBlockEntity(chest)).removeItem(0, 5);
			pig.setCustomName(Component.literal("after"));
			player.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
			scene.server.getPlayerList().remove(player);
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && !inMemory(level, pigId), 300,
					"the far chunk and its entities unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> afterTheStoreIsReadAgain(scene, tickets, session, chunk, stone, chest,
								pigId, keptId, profile));
					});
		});
	}

	private static void afterTheStoreIsReadAgain(WorldHistoryScene scene, GameTestChunkTickets tickets,
			WholeWorldSession session, ChunkPos chunk, BlockPos stone, BlockPos chest, UUID pigId, UUID keptId,
			GameProfile profile) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.rewound();
		// as after a restart: no session is open, and the level holds the store it read from its file
		session.close();
		PendingStore written = PendingStore.existing(level);
		helper.assertTrue(written != null && written == PendingStore.existingGlobal(scene.server)
				&& written.patch(chunk.toLong()) != null && written.hasTombstone(pigId)
				&& written.player(profile.getId()) != null, "Fixture: a patch, a stale copy and an offline player wait");
		PendingStore read = PendingStore.load(written.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
		level.getDataStorage().set(PendingStore.NAME, read);
		PendingStore.clearFlags();
		PendingWork.levelLoaded(level);
		helper.assertTrue(PendingStore.existing(level) == read && PendingStore.anyPatch && PendingStore.anyTombstone
				&& PendingStore.anyPlayer, "the level holds the store that was read, and its hooks are on again");
		helper.assertTrue(read.patchCount() == written.patchCount() && read.patchBytes() == written.patchBytes()
				&& read.patch(chunk.toLong()).sequence == written.patch(chunk.toLong()).sequence
				&& read.patch(chunk.toLong()).blocks() == 1, "the patch is read as it was written");
		long patched = read.patch(chunk.toLong()).sequence;
		helper.assertTrue(read.nextSequence() > patched,
				"a patch made after the restart gets a later number, so a chunk that carries this one's is not passed over");

		tickets.holdChunk(chunk);
		helper.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "the patch that was read is applied as the chunk loads");
		ItemStack diamonds = ((ChestBlockEntity) level.getBlockEntity(chest)).getItem(0);
		helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5, "with the chest's contents: " + diamonds);
		helper.assertTrue(level.getChunk(chunk.x, chunk.z).getData(ModDataAttachmentTypes.HISTORY_PATCH_SEQ) >= patched,
				"and the chunk carries the patch's number");
		scene.when(() -> level.getEntity(keptId) != null, 200, "the far chunk's stored entities load", () -> {
			Entity pigNow = level.getEntity(pigId);
			helper.assertTrue(pigNow != null && !pigNow.hasCustomName(), "the pig is the mark's, not the stored copy");
			helper.assertTrue(!read.hasTombstone(pigId), "the stale copy was stopped by the record that was read");
			ServerPlayer back = scene.login(profile);
			helper.assertTrue(back.getInventory().getItem(0).is(Items.DIRT), "the offline player logs in with what his file holds");
			helper.runAfterDelay(1, () -> {
				ServerPlayer now = scene.online(profile.getId());
				helper.assertTrue(now != null && now.getInventory().getItem(0).is(Items.DIAMOND),
						"and is put back to the data that was read, at the end of his login's tick");
				helper.assertTrue(read.players().isEmpty(), "nothing of his waits any more");
				helper.succeed();
			});
		});
	}

	// Two actual rewind patches are applied by their chunk load events, with just one relief ticket at a time.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "pending_relief")
	public static void overItsCapThePendingStoreLoadsItsOldestPatchedChunks(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos first = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 22));
		ChunkPos second = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 23));
		tickets.holdChunk(first);
		tickets.holdChunk(second);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		BlockPos firstStone = first.getBlockAt(4, y, 4);
		BlockPos secondStone = second.getBlockAt(4, y, 4);
		scene.afterTest(() -> {
			HistorySettings.setPendingCapForTest(null);
			clearFarPlace(level, first, firstStone);
			clearFarPlace(level, second, secondStone);
		});
		level.setBlockAndUpdate(firstStone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(secondStone, Blocks.STONE.defaultBlockState());
		WholeWorldSession session = scene.open("pending_relief");

		helper.runAfterDelay(1, () -> {
			level.setBlockAndUpdate(firstStone, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(secondStone, Blocks.AIR.defaultBlockState());
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, first.toLong()) == null
					&& LoadedChunks.find(level, second.toLong()) == null, 300, "the far chunks unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> afterRewindOfTwoUnloadedChunks(scene, session, first, second,
								firstStone, secondStone));
					});
		});
	}

	private static void afterRewindOfTwoUnloadedChunks(WorldHistoryScene scene, WholeWorldSession session,
			ChunkPos first, ChunkPos second, BlockPos firstStone, BlockPos secondStone) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		RewindSummary summary = scene.rewound();
		helper.assertTrue(summary.chunksPatchedLater() == 2, "both unloaded chunks got a patch: " + summary.chunksPatchedLater());
		session.close();
		PendingStore store = PendingStore.existing(level);
		helper.assertTrue(store != null && store.patch(first.toLong()) != null && store.patch(second.toLong()) != null,
				"which wait in the level's pending store");
		boolean firstIsOlder = store.patch(first.toLong()).sequence < store.patch(second.toLong()).sequence;
		ChunkPos older = firstIsOlder ? first : second;
		ChunkPos newer = firstIsOlder ? second : first;
		BlockPos olderStone = firstIsOlder ? firstStone : secondStone;
		BlockPos newerStone = firstIsOlder ? secondStone : firstStone;
		long olderSequence = store.patch(older.toLong()).sequence;
		long newerSequence = store.patch(newer.toLong()).sequence;

		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		HistorySettings.setPendingCapForTest(Long.MAX_VALUE);
		advanceHistoryTicks(runtime, 20);
		helper.assertTrue(LoadedChunks.find(level, older.toLong()) == null && LoadedChunks.find(level, newer.toLong()) == null
				&& pendingReliefTicket(level, older) == null && pendingReliefTicket(level, newer) == null,
				"under its cap the store makes no chunk request");

		// Read the patch stamp and restored block on load, before releasing the ticket can let the chunk unload again.
		List<ChunkPos> replayed = new ArrayList<>(2);
		Consumer<ChunkEvent.Load> recordReplay = event -> {
			if (event.getLevel() == level && event.getChunk() instanceof LevelChunk chunk) {
				if (restoredPatch(chunk, older, olderStone, olderSequence)) {
					replayed.add(older);
				}
				else if (restoredPatch(chunk, newer, newerStone, newerSequence)) {
					replayed.add(newer);
				}
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChunkEvent.Load.class, recordReplay);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(recordReplay));

		HistorySettings.setPendingCapForTest(0L);
		requestColdPatch(helper, runtime, older);
		helper.assertTrue(pendingReliefTicket(level, newer) == null && LoadedChunks.find(level, newer.toLong()) == null,
				"the newer patch must wait for the oldest request");
		scene.when(() -> replayed.size() >= 2 && pendingReliefTicket(level, older) == null
				&& pendingReliefTicket(level, newer) == null, 240, "both patches replay and release their tickets", () -> {
					helper.assertTrue(replayed.equals(List.of(older, newer)), "pending patches replayed out of order: " + replayed);
					helper.succeed();
				});
	}

	private static boolean restoredPatch(LevelChunk chunk, ChunkPos pos, BlockPos stone, long sequence) {
		return chunk.getPos().equals(pos) && chunk.getData(ModDataAttachmentTypes.HISTORY_PATCH_SEQ) == sequence
				&& chunk.getBlockState(stone).is(Blocks.STONE);
	}

	@NoGameTestChunkMargin
	@GameTest(template = "empty", batch = BATCH + "pending_relief_timeout")
	public static void pendingReliefReleasesTimedOutAndCancelledTickets(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		ChunkPos far = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 26));
		PendingStore store = PendingStore.of(level);
		CompoundTag saved = new CompoundTag();
		saved.putLong("seq", store.nextSequence());
		saved.putInt("minY", level.getMinBuildHeight());
		ChunkPatch patch = ChunkPatch.load(saved, level.registryAccess().lookupOrThrow(Registries.BLOCK));
		store.putPatch(far.toLong(), patch);
		scene.afterTest(() -> {
			HistorySettings.setPendingCapForTest(null);
			store.removePatch(far.toLong());
			PendingStore.refreshFlags(scene.server);
		});

		// Advance history only, so the real ticket stays on a cold chunk while its request times out.
		HistoryRuntime runtime = HistoryRuntime.of(scene.server);
		HistorySettings.setPendingCapForTest(0L);
		requestColdPatch(helper, runtime, far);
		advanceHistoryTicks(runtime, 99);
		helper.assertTrue(pendingReliefTicket(level, far) != null, "pending relief ticket released before the deadline");
		runtime.tickEnd();
		helper.assertTrue(pendingReliefTicket(level, far) == null && store.patch(far.toLong()) == patch,
				"timed-out relief must release its ticket and keep its patch queued");

		requestColdPatch(helper, runtime, far);
		HistorySettings.setPendingCapForTest(Long.MAX_VALUE);
		runtime.tickEnd();
		helper.assertTrue(pendingReliefTicket(level, far) == null && store.patch(far.toLong()) == patch,
				"relief cancelled under the cap must release its ticket and keep its patch queued");
		helper.succeed();
	}

	private static void advanceHistoryTicks(HistoryRuntime runtime, int count) {
		for (int tick = 0; tick < count; tick++) {
			runtime.tickEnd();
		}
	}

	private static void requestColdPatch(GameTestHelper helper, HistoryRuntime runtime, ChunkPos pos) {
		ServerLevel level = helper.getLevel();
		helper.assertTrue(LoadedChunks.find(level, pos.toLong()) == null, "fixture chunk must start cold");
		for (int tick = 0; tick < 20; tick++) {
			runtime.tickEnd();
			helper.assertTrue(LoadedChunks.find(level, pos.toLong()) == null,
					"Pending relief synchronously loaded its oldest cold chunk");
			Ticket<?> ticket = pendingReliefTicket(level, pos);
			if (ticket != null) {
				helper.assertTrue(ticket.getTicketLevel() == ChunkLevel.byStatus(FullChunkStatus.FULL) && !ticket.isForceTicks(),
						"pending relief must hold just the requested FULL chunk");
				return;
			}
		}
		helper.fail("pending relief did not request the oldest cold chunk");
	}

	@Nullable
	private static Ticket<?> pendingReliefTicket(ServerLevel level, ChunkPos pos) {
		try {
			var tickets = DistanceManager.class.getDeclaredField("tickets");
			tickets.setAccessible(true);
			DistanceManager manager = level.getChunkSource().chunkMap.getDistanceManager();
			Object entries = ((Long2ObjectMap<?>) tickets.get(manager)).get(pos.toLong());
			if (entries instanceof Iterable<?> active) {
				for (Object entry : active) {
					if (entry instanceof Ticket<?> ticket && ticket.getType().toString().equals("rotp_history_pending_relief")) {
						return ticket;
					}
				}
			}
			return null;
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError("Could not read pending relief tickets", exception);
		}
	}

	// The range the owner set for Bites the Dust: a session records, and its rewind reaches, the chunks a player has
	// had in his view since the mark and what stands in them. A loaded chunk no player has been near keeps what it
	// holds and costs the session nothing; once a player has come to it, it goes back to what it held when he first saw
	// it. Players, the time and the world's saved data go back whatever the range.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "range")
	public static void aRewindWithARangeReachesOnlyWhatPlayersHaveBeenNear(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos far = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 21));
		tickets.holdChunk(far);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		BlockPos nearStone = scene.at(1, 2, 1);
		BlockPos farStone = far.getBlockAt(4, y, 4);
		scene.afterTest(() -> clearFarPlace(level, far, farStone));
		level.setBlockAndUpdate(nearStone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(farStone, Blocks.STONE.defaultBlockState());
		Pig nearPig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 1));
		nearPig.setNoGravity(true);
		nearPig.setNoAi(true);
		Pig farPig = pig(level, far.getBlockAt(8, y + 2, 8));
		UUID nearPigId = nearPig.getUUID();
		UUID farPigId = farPig.getUUID();
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		UUID playerId = player.getUUID();
		Vec3 playerPlace = player.position();
		WholeWorldSession[] session = new WholeWorldSession[1];
		UUID[] late = new UUID[3];

		// a player's view follows him with the chunk map's next tick: the mark waits for it
		helper.runAfterDelay(2, () -> session[0] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_range"), null)
				.withRange(WholeWorldRequest.Range.NEAR_PLAYERS)));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(session[0].reaches(level.dimension(), new ChunkPos(nearStone)),
					"the chunks around the player are in reach");
			helper.assertTrue(!session[0].reaches(level.dimension(), far), "a loaded chunk no player is near is not");
			level.setBlockAndUpdate(nearStone, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(farStone, Blocks.AIR.defaultBlockState());
			nearPig.setCustomName(Component.literal("after"));
			farPig.setCustomName(Component.literal("after"));
			late[0] = stand(level, scene.at(3, 2, 3)).getUUID();
			late[1] = stand(level, far.getBlockAt(10, y + 2, 8)).getUUID();
		});
		helper.runAfterDelay(4, () -> scene.rewind(session[0], RewindRequest.EVERYTHING));
		helper.runAfterDelay(5, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(level.getBlockState(nearStone).is(Blocks.STONE), "in reach: the block is back");
			Entity nearPigNow = level.getEntity(nearPigId);
			helper.assertTrue(nearPigNow != null && nearPigNow != nearPig && !nearPigNow.hasCustomName(),
					"in reach: the pig is the mark's");
			helper.assertTrue(level.getEntity(late[0]) == null, "in reach: what was created after the mark is gone");
			helper.assertTrue(level.getBlockState(farStone).isAir(), "out of reach: the block stays as it is");
			helper.assertTrue(level.getEntity(farPigId) == farPig && farPig.hasCustomName(),
					"out of reach: the pig keeps its object and what it became");
			helper.assertTrue(level.getEntity(late[1]) != null, "out of reach: what was created after the mark stays");
			helper.assertTrue(summary.blocksRestored() == 1, "one block written back: " + summary);
			helper.assertTrue(session[0].usage().journalledBlocks() == 0,
					"the far block's change was not recorded: " + session[0].usage().journalledBlocks());
			BlockPos farPlace = far.getBlockAt(8, y + 2, 4);
			scene.online(playerId).teleportTo(level, farPlace.getX() + 0.5, farPlace.getY(), farPlace.getZ() + 0.5, 0.0F, 0.0F);
		});
		helper.runAfterDelay(7, () -> {
			helper.assertTrue(session[0].reaches(level.dimension(), far), "a chunk a player has come to is in reach from then on");
			// what it held when he first saw it: no stone, the pig as it became, the first stand
			level.setBlockAndUpdate(farStone, Blocks.GOLD_BLOCK.defaultBlockState());
			farPig.setCustomName(Component.literal("later"));
			late[2] = stand(level, far.getBlockAt(12, y + 2, 8)).getUUID();
		});
		helper.runAfterDelay(8, () -> scene.rewind(session[0], RewindRequest.EVERYTHING));
		helper.runAfterDelay(9, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(level.getBlockState(farStone).isAir(),
					"now in reach: the far block is what it was at first sight, not at the mark");
			Entity farPigNow = level.getEntity(farPigId);
			helper.assertTrue(farPigNow != null && farPigNow != farPig && farPigNow.hasCustomName()
					&& "after".equals(farPigNow.getCustomName().getString()), "the far pig is as it was at first sight");
			helper.assertTrue(level.getEntity(late[1]) != null, "the stand that stood there at first sight stays");
			helper.assertTrue(level.getEntity(late[2]) == null, "and the one created there since is gone");
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(now != null && now.position().distanceToSqr(playerPlace) < 1.0E-6,
					"the player is back at his place of the mark, as with any range: " + (now != null ? now.position() : null));
			helper.assertTrue(summary.blocksRestored() == 1 && summary.playersRestored() == 1,
					"one block and one player: " + summary);
			helper.succeed();
		});
	}

	static Pig pig(ServerLevel level, BlockPos pos) {
		Pig pig = EntityType.PIG.create(level);
		pig.setPos(pos.getBottomCenter());
		pig.setNoGravity(true);
		pig.setNoAi(true);
		pig.setPersistenceRequired();
		level.addFreshEntity(pig);
		return pig;
	}

	// the game test world is kept between runs: a scene away from its cell takes its blocks and entities out again
	static void clearFarPlace(ServerLevel level, ChunkPos chunk, BlockPos... blocks) {
		for (BlockPos pos : blocks) {
			Clearable.tryClear(level.getBlockEntity(pos));
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		AABB box = new AABB(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(),
				chunk.getMaxBlockX() + 1.0, level.getMaxBuildHeight(), chunk.getMaxBlockZ() + 1.0);
		for (Entity entity : level.getEntities((Entity) null, box, entity -> !(entity instanceof Player))) {
			entity.discard();
		}
	}

	private static ArmorStand stand(ServerLevel level, BlockPos pos) {
		ArmorStand stand = EntityType.ARMOR_STAND.create(level);
		stand.setPos(pos.getBottomCenter());
		stand.setNoGravity(true);
		level.addFreshEntity(stand);
		return stand;
	}

	private static boolean inMemory(ServerLevel level, UUID uuid) {
		return ((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager().isLoaded(uuid);
	}

	// A player who is offline at the rewind: his data waits in the pending store. If the world is saved first, his file
	// gets it with the save; if he logs in first, he is put back at the end of that tick.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "offline")
	public static void anOfflinePlayerIsPutBackWithTheWorldsSaveOrAtHisLogin(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer saved = scene.player(1.5, 2.0, 1.5);
		ServerPlayer returning = scene.player(3.5, 2.0, 3.5);
		GameProfile returningProfile = returning.getGameProfile();
		saved.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		returning.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("offline");

		helper.runAfterDelay(1, () -> {
			saved.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
			returning.getInventory().setItem(0, new ItemStack(Items.DIRT, 1));
			scene.server.getPlayerList().remove(saved);
			scene.server.getPlayerList().remove(returning);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(summary.playersLater() == 2 && summary.playersRestored() == 0,
					"both offline players wait: " + summary.playersLater());
			PendingStore store = PendingStore.existingGlobal(scene.server);
			helper.assertTrue(store != null && store.player(saved.getUUID()) != null && PendingStore.anyPlayer,
					"their marked data is in the pending store");

			ServerPlayer back = scene.login(returningProfile);
			helper.assertTrue(back.getInventory().getItem(0).is(Items.DIRT), "he logs in with what his file holds");
			PendingWork.worldSaved(scene.server);
			helper.assertTrue(store.player(saved.getUUID()) == null && store.player(back.getUUID()) != null,
					"the world's save settles the one who is offline and leaves the one who is online to his tick's end");
			helper.assertTrue(itemInFile(scene, saved.getUUID()).equals("minecraft:diamond"),
					"the offline player's file holds his marked inventory: " + itemInFile(scene, saved.getUUID()));
		});
		helper.runAfterDelay(4, () -> {
			ServerPlayer now = scene.online(returningProfile.getId());
			helper.assertTrue(now != null && now.getInventory().getItem(0).is(Items.DIAMOND),
					"the player who logged in is at the mark after his login's tick");
			PendingStore store = PendingStore.existingGlobal(scene.server);
			helper.assertTrue(store.players().isEmpty() && !PendingStore.anyPlayer, "nothing waits any more");
			helper.succeed();
		});
	}

	// Another mod fails in the middle of putting a player back at the login: they go on with what their file held, and what
	// waited for them is not written over that by a later save.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "login_failed")
	public static void aPlayerWhoCannotBePutBackAtTheLoginGoesOnWithTheirOwn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		UUID uuid = player.getUUID();
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
		WholeWorldSession session = scene.open("login_failed");
		int[] respawns = { 0 };
		Consumer<PlayerEvent.PlayerRespawnEvent> failsOnce = event -> {
			if (event.getEntity().getUUID().equals(uuid) && ++respawns[0] == 1) {
				throw new IllegalStateException("Injected respawn failure");
			}
		};
		helper.runAfterDelay(1, () -> {
			player.getInventory().setItem(0, new ItemStack(Items.DIRT));
			scene.server.getPlayerList().remove(player);
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(PendingStore.global(scene.server).player(uuid) != null, "Fixture: the player's data waits");
			scene.login(player.getGameProfile());
			NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, failsOnce);
			scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(failsOnce));
		});
		helper.runAfterDelay(3, () -> {
			ServerPlayer now = scene.online(uuid);
			helper.assertTrue(respawns[0] == 2 && now != null && now.getInventory().getItem(0).is(Items.DIRT)
					&& now.connection.player == now, "after " + respawns[0] + " respawns the player holds "
							+ (now != null ? now.getInventory().getItem(0) : "nothing and is gone"));
			scene.server.getPlayerList().remove(now);
			PendingWork.worldSaved(scene.server);
			helper.assertTrue(itemInFile(scene, uuid).equals("minecraft:dirt"),
					"a later save writes over the player's file: " + itemInFile(scene, uuid));
			helper.succeed();
		});
	}

	// An offline player's file that cannot be replaced keeps his data waiting, and no save leaves a temporary file behind.
	@GameTest(template = "empty", batch = BATCH + "offline_write")
	public static void aFailedOfflineWriteLeavesNoTemporaryFile(GameTestHelper helper) throws IOException {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(1.5, 2.0, 1.5);
		UUID uuid = player.getUUID();
		EntityImage image = EntityImages.image(player, EntityImages.savePlayer(player));
		scene.server.getPlayerList().remove(player);
		Path directory = scene.server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		// a backup that cannot be deleted: vanilla's replace gives up and the write fails
		Path blocker = directory.resolve(uuid + ".dat_old");
		PendingStore store = PendingStore.global(scene.server);
		try {
			Files.createDirectories(blocker);
			Files.writeString(blocker.resolve("keep"), "x");
			store.putPlayer(uuid, image);
			PendingWork.worldSaved(scene.server);
			PendingWork.worldSaved(scene.server);
			List<Path> temporary = temporaryFiles(directory, uuid);
			helper.assertTrue(store.player(uuid) != null, "Fixture: the failed write settled the offline player");
			helper.assertTrue(temporary.isEmpty(), "failed writes left temporary files: " + temporary);
		}
		finally {
			store.removePlayer(uuid);
			PendingStore.refreshFlags(scene.server);
			for (Path file : temporaryFiles(directory, uuid)) {
				Files.deleteIfExists(file);
			}
			Files.deleteIfExists(blocker.resolve("keep"));
			Files.deleteIfExists(blocker);
		}
		helper.succeed();
	}

	private static List<Path> temporaryFiles(Path directory, UUID uuid) throws IOException {
		try (Stream<Path> files = Files.list(directory)) {
			return files.filter(file -> file.getFileName().toString().startsWith(uuid + "-")).toList();
		}
	}

	private static String itemInFile(WorldHistoryScene scene, UUID uuid) {
		Path file = scene.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat");
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			return tag.getList("Inventory", 10).getCompound(0).getString("id");
		}
		catch (IOException exception) {
			return "unreadable: " + exception;
		}
	}
}
