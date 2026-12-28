package rotp.core.gametest;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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

	// A mark that asks for a block entity where no block can have one: that block is left out with the other half of the
	// door, and the door lies there once, after each of two rewinds. The rest of the world goes back.
	@GameTest(template = "empty", batch = BATCH + "block_entity")
	public static void whatCannotComeBackIsLeftOutAndTheRestGoesOn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(1);
		BlockPos door = scene.at(1, 1, 1);
		BlockPos stone = scene.at(3, 1, 3);
		int silently = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		scene.level.setBlock(door, Blocks.IRON_DOOR.defaultBlockState(), silently);
		scene.level.setBlock(door.above(), Blocks.IRON_DOOR.defaultBlockState()
				.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), silently);
		scene.level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
		WholeWorldSessionImpl session = (WholeWorldSessionImpl) scene.open("transaction_block_entity");
		helper.runAfterDelay(1, () -> {
			scene.level.destroyBlock(door, false);
			scene.level.setBlockAndUpdate(stone, Blocks.GOLD_BLOCK.defaultBlockState());
			helper.assertTrue(scene.level.getBlockState(door.above()).isAir(), "Fixture: half a door stands");
			ChunkImage image = new ChunkImage();
			image.blockEntities.put(door.asLong(), TagBytes.of(new CompoundTag()));
			session.levels.get(scene.level.dimension()).chunks.put(new ChunkPos(door).toLong(), image);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(scene.rewound().blockEntitiesSkipped() == 2 && scene.level.getBlockState(stone).is(Blocks.STONE),
					"one bad block entity kept the rest from going back: " + scene.summary);
			assertDoorLiesThere(scene, door);
			helper.assertTrue(session.usage().journalledBlocks() == 2,
					"the journal forgot what is still owed: " + session.usage().journalledBlocks());
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			assertDoorLiesThere(scene, door);
			helper.succeed();
		});
	}

	private static void assertDoorLiesThere(WorldHistoryScene scene, BlockPos door) {
		List<ItemEntity> lying = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(door).inflate(3.0));
		scene.helper.assertTrue(scene.level.getBlockState(door).isAir() && scene.level.getBlockState(door.above()).isAir()
				&& lying.size() == 1 && lying.get(0).getItem().is(Items.IRON_DOOR) && lying.get(0).getItem().getCount() == 1,
				"a door that cannot come back lies there once: " + lying + ", standing " + scene.level.getBlockState(door));
	}

	// Another mod turns away the pig made anew, and then the one that was there a moment ago too: about that one it has no
	// say. The pig stays as it was, once, and the rest of the world goes back.
	@GameTest(template = "empty", batch = BATCH + "entity")
	public static void anEntityThatIsTurnedAwayStaysAsItWas(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Pig pig = pig(helper);
		BlockPos placed = scene.at(3, 2, 2);
		WholeWorldSession session = scene.open("transaction_entity");
		int[] joins = onJoin(scene, pig.getUUID(), (event, attempt) -> event.setCanceled(attempt <= 2));
		helper.runAfterDelay(1, () -> {
			pig.setCustomName(Component.literal("live"));
			scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			Entity kept = scene.level.getEntity(pig.getUUID());
			helper.assertTrue(joins[0] == 2 && summary.entitiesLeft() >= 1 && kept instanceof Pig && kept.hasCustomName()
					&& scene.level.getEntities(EntityType.PIG, other -> other.getUUID().equals(pig.getUUID())).size() == 1,
					"after a rejected join the pig must stay as it was, once: " + kept + ", joins " + joins[0] + ", " + summary);
			helper.assertTrue(scene.level.getBlockState(placed).isAir(), "one entity kept the rest from going back");
			helper.succeed();
		});
	}

	// A chest boat was broken since the mark, and another mod turns it away as it comes back: its cargo lies there, once.
	@GameTest(template = "empty", batch = BATCH + "laden")
	public static void theCargoOfABoatThatIsTurnedAwayLiesThereOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Vec3 place = scene.at(2, 2, 2).getBottomCenter();
		ChestBoat boat = new ChestBoat(scene.level, place.x, place.y, place.z);
		boat.setItem(0, new ItemStack(Items.EMERALD, 4));
		scene.level.addFreshEntity(boat);
		WholeWorldSession session = scene.open("transaction_laden");
		int[] joins = onJoin(scene, boat.getUUID(), (event, attempt) -> event.setCanceled(true));
		helper.runAfterDelay(1, () -> {
			boat.kill();
			helper.assertTrue(scene.itemsAround() > 0, "Fixture: a broken boat spills its cargo");
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			int cargo = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.at(2, 2, 2)).inflate(5.0)).stream()
					.mapToInt(item -> item.getItem().is(Items.EMERALD) ? item.getItem().getCount() : 0).sum();
			helper.assertTrue(joins[0] == 1 && scene.level.getEntity(boat.getUUID()) == null && cargo == 4,
					"instead of 4 emeralds " + cargo + " lie where the boat was turned away, joins " + joins[0]);
			helper.succeed();
		});
	}

	// The one thing that keeps an entity of the world from coming back when a rewind is taken back: another one took its
	// UUID meanwhile.
	@GameTest(template = "empty", batch = BATCH + "entity_inverse")
	public static void rejectedEntityInverseReportsPartialRecovery(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Pig pig = pig(helper);
		BlockPos placed = scene.at(3, 2, 2);
		WholeWorldSession session = scene.open("transaction_entity_inverse");
		int[] joins = onJoin(scene, pig.getUUID(), (event, attempt) -> {
			if (attempt == 2) {
				event.setCanceled(true);
				Pig twin = EntityType.PIG.create(scene.level);
				twin.setUUID(pig.getUUID());
				twin.setPos(pig.position());
				scene.level.addFreshEntity(twin);
			}
		});
		exercise(scene, session, () -> {
			pig.setCustomName(Component.literal("live"));
			scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
		}, HistoryTransactionGameTests::failLater, (rewind, outcome) -> {
			helper.assertTrue(joins[0] == 3 && outcome.status() == AtomicRollbackJournal.Status.INVERSE_FAILED
					&& rewind.status() == RewindTransaction.Status.INVERSE_FAILED,
					"that the pig could not be put back must be visible to both callers: " + outcome.status() + ", " + rewind.status()
							+ ", joins " + joins[0]);
			helper.assertTrue(scene.level.getBlockState(placed).is(Blocks.GOLD_BLOCK),
					"the independent block inverse must still run");
		});
	}

	private static Pig pig(GameTestHelper helper) {
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
		pig.setNoGravity(true);
		return pig;
	}

	/** @param answer what to do at the entity's first, second, ... join from now on; @return how often it joined */
	private static int[] onJoin(WorldHistoryScene scene, UUID uuid, BiConsumer<EntityJoinLevelEvent, Integer> answer) {
		int[] joins = { 0 };
		Consumer<EntityJoinLevelEvent> listener = event -> {
			if (event.getEntity().getUUID().equals(uuid)) {
				answer.accept(event, ++joins[0]);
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
		BlockPos table = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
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
		exercise(scene, scene.open("transaction_player"), () -> {
			player.getInventory().setItem(0, new ItemStack(Items.COAL));
			player.containerMenu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(scene.level, table));
			player.containerMenu.getSlot(1).set(new ItemStack(Items.IRON_INGOT, 4));
		}, null, (rewind, outcome) -> {
			ServerPlayer current = scene.online(player.getUUID());
			helper.assertTrue(outcome.fullyRestored() && seen[0] == 1 && current != null
					&& current.getInventory().getItem(0).is(Items.COAL),
					"a failed player callback must restore the live inventory");
			helper.assertTrue(current.getInventory().countItem(Items.IRON_INGOT) == 4 && scene.itemsAround() == 0,
					"what lay in the crafting table is in the inventory once: " + current.getInventory().countItem(Items.IRON_INGOT)
							+ ", lying " + scene.itemsAround());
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
	public static void aPatchLeavesOutTheBlockThatCannotComeBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos pos = scene.at(1, 2, 1);
		LevelChunk chunk = level.getChunkAt(pos);
		BlockPos stone = pos.above();
		level.setBlockAndUpdate(pos, Blocks.GOLD_BLOCK.defaultBlockState());
		ChunkPage page = new ChunkPage();
		page.put(ChunkPage.pack(pos, level.getMinBuildHeight()), Blocks.IRON_BLOCK.defaultBlockState());
		page.put(ChunkPage.pack(stone, level.getMinBuildHeight()), Blocks.STONE.defaultBlockState());
		CompoundTag invalid = new CompoundTag();
		invalid.putInt("x", pos.getX());
		invalid.putInt("y", pos.getY());
		invalid.putInt("z", pos.getZ());
		ChunkImage image = new ChunkImage();
		image.blockEntities.put(pos.asLong(), TagBytes.of(invalid));
		List<Runnable> later = new ArrayList<>();
		ChunkPatch.of(1, UUID.randomUUID(), level.getMinBuildHeight(), page, image).apply(level, chunk, null, later::add);
		helper.assertTrue(chunk.getBlockState(pos).isAir() && chunk.getBlockState(stone).is(Blocks.STONE)
				&& scene.itemsAround() == 0, "the patch lays nothing while its chunk loads, and the rest of it is written: "
						+ chunk.getBlockState(pos) + ", " + chunk.getBlockState(stone) + ", lying " + scene.itemsAround());
		later.forEach(Runnable::run);
		List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0));
		helper.assertTrue(lying.size() == 1 && lying.get(0).getItem().is(Items.IRON_BLOCK),
				"the block that cannot come back lies there at the end of the tick: " + lying);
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
			PendingWork.chunkLoaded(level, chunk, id -> {
				throw new IllegalStateException("Injected history patch failure");
			}, Runnable::run);
			helper.assertTrue(level.getBlockState(written) == before, "Fixture: the patch did not fail");
			Long stamp = chunk.getExistingDataOrNull(ModDataAttachmentTypes.HISTORY_PATCH_SEQ.get());
			helper.assertTrue(stamp != null && stamp == sequence && store.patch(pos.toLong()) != null,
					"the chunk does not carry the failed patch's stamp until its save takes the patch out: " + stamp);
			level.setBlockAndUpdate(written, Blocks.GOLD_BLOCK.defaultBlockState());
			level.setBlockAndUpdate(machine, Blocks.CHEST.defaultBlockState());
			PendingWork.chunkLoaded(level, chunk, id -> null, Runnable::run);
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
