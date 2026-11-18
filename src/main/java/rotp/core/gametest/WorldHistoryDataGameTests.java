package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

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
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world-history service beyond what is in memory at a rewind: world saved data, the parts of the world that are
 * not loaded (a chunk, the entities stored with it, a player who is offline), the caps, and the ranged mark session.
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

		// its block cap closes it at the tick's end
		OpenResult<RangedMarkSession> small = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_ranged_small"), null, new ChunkPos(stone), 0, 2, false));
		scene.track(small.session());
		level.setBlockAndUpdate(scene.at(1, 3, 1), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(scene.at(2, 3, 1), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(scene.at(3, 3, 1), Blocks.STONE.defaultBlockState());
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(small.session().state() == HistorySession.State.CLOSED
					&& small.session().closeReason() == HistoryCloseReason.BUDGET,
					"a ranged session over its block cap is closed: " + small.session().closeReason());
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
		level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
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

		helper.runAfterDelay(1, () -> {
			level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
			((ChestBlockEntity) level.getBlockEntity(chest)).removeItem(0, 5);
			pig.setCustomName(Component.literal("after"));
			lateId[0] = stand(level, chunk.getBlockAt(10, y + 2, 8)).getUUID();
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && !inMemory(level, pigId), 300,
					"the far chunk and its entities unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> afterRewindOfUnloadedChunk(scene, tickets, chunk, stone, chest, pigId,
								keptId, lateId[0]));
					});
		});
	}

	private static void afterRewindOfUnloadedChunk(WorldHistoryScene scene, GameTestChunkTickets tickets, ChunkPos chunk,
			BlockPos stone, BlockPos chest, UUID pigId, UUID keptId, UUID lateId) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		RewindSummary summary = scene.rewound();
		helper.assertTrue(summary.chunksPatchedLater() == 1, "the unloaded chunk got a patch: " + summary.chunksPatchedLater());
		PendingStore store = PendingStore.existing(level);
		helper.assertTrue(store != null && store.patch(chunk.toLong()) != null && PendingStore.anyPatch,
				"which waits in the level's pending store");
		helper.assertTrue(store.patch(chunk.toLong()).blocks() == 1, "with the one block that changed");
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
