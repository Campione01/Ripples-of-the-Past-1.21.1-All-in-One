package rotp.core.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Noted places and area writes through their public entry, one test for each way a write could do harm: half a place
 * written, half a place left by a crash, somebody's full container taken away, another power in the same tick or across
 * the write. {@link AreaHistoryEdgeCaseGameTests} has what a write leaves alone or does without.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaHistoryGameTests {
	private static final String BATCH = "jojo_ripples_area_history_";
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_area_history");
	static final LevelResource WRITES = new LevelResource("data/jojo_ripples_areas/writes");
	static final int WAIT_TICKS = 1000;

	private AreaHistoryGameTests() {}

	// ---- what the tests share

	/** A scene whose notes and writes are forgotten however its test ends. */
	static WorldHistoryScene scene(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(() -> {
			ours(AreaHistory.notes(scene.server)).forEach(id -> AreaHistory.forgetNote(scene.server, id));
			ours(AreaHistory.writes(scene.server)).forEach(id -> AreaHistory.forgetWrite(scene.server, id));
		});
		return scene;
	}

	static List<UUID> ours(List<AreaEntry> entries) {
		return entries.stream().map(AreaEntry::label).filter(label -> label.source().equals(SOURCE)).map(AreaLabel::id).toList();
	}

	/** A place can be noted once its creatures have been read, which a chunk that ticks may still wait for. */
	static void whenLoaded(WorldHistoryScene scene, AreaShape shape, Runnable then) {
		scene.when(() -> settled(shape.chunksWithEdge().stream().allMatch(chunk ->
				LoadedChunks.find(scene.level, chunk.toLong()) != null && scene.level.areEntitiesLoaded(chunk.toLong()))),
				WAIT_TICKS, "the place is loaded with its creatures", then);
	}

	static AreaLabel label() {
		return labelOf(null);
	}

	static AreaLabel labelOf(@Nullable UUID owner) {
		return new AreaLabel(UUID.randomUUID(), SOURCE, owner, new CompoundTag());
	}

	static UUID note(WorldHistoryScene scene, AreaShape shape) {
		AreaLabel label = label();
		AreaRefusal refusal = AreaHistory.note(scene.level, shape, label);
		scene.helper.assertTrue(refusal == AreaRefusal.NONE, "the place must be noted: " + refusal);
		return label.id();
	}

	/** Runs a step at this tick's safe point and goes on a tick later; a check that fails in the step fails the test. */
	static void atSafePoint(WorldHistoryScene scene, Runnable step, Runnable then) {
		List<RuntimeException> failures = new ArrayList<>();
		boolean[] done = new boolean[1];
		scene.helper.assertTrue(WorldHistory.runAtSafePoint(scene.server, () -> {
			try {
				step.run();
				done[0] = true;
			}
			catch (RuntimeException failure) {
				failures.add(failure);
			}
		}), "the safe point must take the work");
		scene.helper.runAfterDelay(1, () -> {
			if (!failures.isEmpty()) {
				throw failures.getFirst();
			}
			scene.helper.assertTrue(done[0], "the work must have run at the safe point");
			then.run();
		});
	}

	/** The error of a test's own listener that comes out of the step; null if none does. */
	@Nullable
	static Error errorFrom(Runnable step) {
		try {
			step.run();
			return null;
		}
		catch (NoSuchMethodError error) {
			return error;
		}
	}

	static void set(WorldHistoryScene scene, BlockPos pos, BlockState state) {
		SilentBlocks.set(scene.level, pos, state);
		scene.helper.assertTrue(scene.level.getBlockState(pos) == state, "Fixture: " + state + " at " + pos);
	}

	static void air(WorldHistoryScene scene, BlockPos... positions) {
		for (BlockPos pos : positions) {
			set(scene, pos, Blocks.AIR.defaultBlockState());
		}
	}

	static BaseContainerBlockEntity container(ServerLevel level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof BaseContainerBlockEntity container ? container : null;
	}

	static void fill(WorldHistoryScene scene, BlockPos pos, Item item, int count) {
		container(scene.level, pos).setItem(0, new ItemStack(item, count));
	}

	static boolean holds(ServerLevel level, BlockPos pos, Item item, int count) {
		BaseContainerBlockEntity container = container(level, pos);
		return container != null && container.getItem(0).is(item) && container.getItem(0).getCount() == count;
	}

	static Pig pig(ServerLevel level, Vec3 at) {
		Pig pig = EntityType.PIG.create(level);
		pig.setPos(at);
		pig.setNoAi(true);
		pig.setNoGravity(true);
		level.addFreshEntity(pig);
		return pig;
	}

	static long countOf(ServerLevel level, AABB box, UUID uuid) {
		return level.getEntities((Entity) null, box, entity -> entity.getUUID().equals(uuid) && entity.isAlive()).size();
	}

	/**
	 * Everything a write could touch in and around the scene's cell, at one moment.
	 *
	 * @param ticks what blocks are about to do and when, as a chunk saves it
	 */
	record Picture(Map<BlockPos, BlockState> blocks, Map<BlockPos, CompoundTag> data, Map<BlockPos, CompoundTag> ticks,
			Set<BlockPos> claimable, Map<UUID, CompoundTag> entities, Map<UUID, CompoundTag> players) {
		private static final List<String> OF_PLAYERS = List.of("Pos", "Health", "foodLevel", "XpLevel", "XpP", "XpTotal",
				"Inventory", "EnderItems");

		static Picture of(WorldHistoryScene scene) {
			ServerLevel level = scene.level;
			Picture picture = new Picture(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashSet<>(), new HashMap<>(),
					new HashMap<>());
			Set<ChunkPos> chunks = new HashSet<>();
			for (BlockPos cell : BlockPos.betweenClosed(scene.at(-1, 0, -1), scene.at(5, 5, 5))) {
				BlockPos pos = cell.immutable();
				chunks.add(new ChunkPos(pos));
				picture.blocks.put(pos, level.getBlockState(pos));
				if (level.getBlockEntity(pos) != null) {
					picture.data.put(pos, level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess()));
				}
				if (level.getPoiManager().getType(pos).isPresent()) {
					picture.claimable.add(pos);
				}
			}
			for (ChunkPos chunk : chunks) {
				for (Tag tag : ((LevelChunkTicks<Block>) level.getChunk(chunk.x, chunk.z).getBlockTicks())
						.save(level.getGameTime(), block -> BuiltInRegistries.BLOCK.getKey(block).toString())) {
					CompoundTag tick = (CompoundTag) tag;
					BlockPos pos = new BlockPos(tick.getInt("x"), tick.getInt("y"), tick.getInt("z"));
					if (picture.blocks.containsKey(pos)) {
						picture.ticks.put(pos, tick);
					}
				}
			}
			for (Entity entity : level.getEntities((Entity) null, area(scene), entity -> true)) {
				if (entity instanceof ServerPlayer player) {
					CompoundTag saved = EntityImages.savePlayer(player);
					CompoundTag chosen = new CompoundTag();
					OF_PLAYERS.forEach(key -> chosen.put(key, saved.get(key)));
					picture.players.put(entity.getUUID(), chosen);
				}
				else {
					picture.entities.put(entity.getUUID(), comparable(EntityImages.save(entity)));
				}
			}
			return picture;
		}

		/** Without the stamp of the rewind that made it, and with the attributes in one order: neither is part of its state. */
		private static CompoundTag comparable(@Nullable CompoundTag saved) {
			if (saved != null) {
				CompoundTag persistent = saved.getCompound("NeoForgeData");
				persistent.remove(EntityImages.STAMP);
				if (persistent.isEmpty()) {
					saved.remove("NeoForgeData");
				}
				saved.getList("attributes", Tag.TAG_COMPOUND)
						.sort(Comparator.comparing(attribute -> ((CompoundTag) attribute).getString("id")));
			}
			return saved;
		}

		static AABB area(WorldHistoryScene scene) {
			return AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(2.0);
		}

		void requireSame(GameTestHelper helper, Picture now, String when) {
			StringBuilder found = new StringBuilder();
			differences("block", blocks, now.blocks, found);
			differences("data", data, now.data, found);
			differences("tick", ticks, now.ticks, found);
			differences("entity", entities, now.entities, found);
			differences("player", players, now.players, found);
			if (!claimable.equals(now.claimable)) {
				found.append(" claimable ").append(claimable).append(" -> ").append(now.claimable);
			}
			helper.assertTrue(found.isEmpty(), when + " nothing may be different, but:" + found);
		}

		private static <K, V> void differences(String what, Map<K, V> before, Map<K, V> now, StringBuilder into) {
			Set<K> keys = new HashSet<>(before.keySet());
			keys.addAll(now.keySet());
			for (K key : keys) {
				if (!java.util.Objects.equals(before.get(key), now.get(key))) {
					into.append(' ').append(what).append(' ').append(key).append(": ").append(before.get(key)).append(" -> ")
							.append(now.get(key)).append(';');
				}
			}
		}
	}

	/** A journal that breaks at the n-th block it hears of. */
	private static final class BreakingJournal implements BlockJournal.Source {
		private int left;

		private BreakingJournal(int at) {
			left = at;
		}

		@Override
		public boolean recording() {
			return true;
		}

		@Override
		public boolean covers(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
			return true;
		}

		@Override
		@Nullable
		public ChunkPage page(ResourceKey<Level> dimension, long chunk) {
			return null;
		}

		@Override
		public ChunkPage createPage(LevelChunk chunk) {
			return new ChunkPage();
		}

		@Override
		public void onRecorded() {
			if (--left == 0) {
				throw new IllegalStateException("A test's journal breaks here");
			}
		}
	}

	// ---- half a place

	// Every fault leaves the scene exactly as it was: in the middle of the blocks, in the middle of the creatures, and at
	// the last step. Then the write that succeeds, taken back exactly, made again, looked at with its edge, and undone.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "half")
	public static void aPlaceIsWrittenWhollyOrNotAtAll(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		whenLoaded(scene, shape, () -> writeWhollyOrNotAtAll(scene, shape));
	}

	private static void writeWhollyOrNotAtAll(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(1, 2, 1);
		BlockPos pillar = scene.at(2, 2, 1);
		BlockPos button = scene.at(1, 2, 3);
		BlockPos torch = scene.at(3, 1, 3);
		BlockPos bedFoot = scene.at(2, 2, 4);
		BlockPos bedHead = scene.at(2, 2, 5);
		BlockPos floor = scene.at(2, 1, 2);
		BlockPos planks = scene.at(3, 3, 1);
		BlockPos fence = scene.at(4, 2, 2);
		BlockPos fenceOutside = scene.at(5, 2, 2);
		BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		fill(scene, chest, Items.DIAMOND, 3);
		set(scene, pillar, Blocks.POLISHED_ANDESITE.defaultBlockState());
		set(scene, pillar.above(), Blocks.POLISHED_ANDESITE.defaultBlockState());
		set(scene, button, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR)
				.setValue(ButtonBlock.POWERED, true));
		level.scheduleTick(button, Blocks.STONE_BUTTON, 20);
		set(scene, torch.below(), Blocks.STONE.defaultBlockState());
		set(scene, torch, Blocks.TORCH.defaultBlockState());
		set(scene, bedFoot, bed.setValue(BedBlock.PART, BedPart.FOOT));
		set(scene, bedHead, bed.setValue(BedBlock.PART, BedPart.HEAD));
		set(scene, fence, Blocks.OAK_FENCE.defaultBlockState());
		Pig gone = pig(level, scene.at(2, 2, 2).getBottomCenter());
		Pig dying = pig(level, scene.at(2, 2, 3).getBottomCenter());
		ArmorStand stand = EntityType.ARMOR_STAND.create(level);
		stand.setPos(scene.at(3, 2, 2).getBottomCenter());
		stand.setNoGravity(true);
		level.addFreshEntity(stand);
		UUID note = note(scene, shape);

		air(scene, chest, pillar, pillar.above(), button, torch, torch.below(), bedFoot, bedHead, fence);
		set(scene, floor, Blocks.GOLD_BLOCK.defaultBlockState());
		set(scene, planks, Blocks.OAK_PLANKS.defaultBlockState());
		set(scene, fenceOutside, Blocks.OAK_FENCE.defaultBlockState());
		gone.remove(Entity.RemovalReason.KILLED);
		dying.setHealth(0.0F);
		stand.remove(Entity.RemovalReason.KILLED);
		ServerPlayer player = scene.player(2.5, 2.0, 1.5);
		UUID playerId = player.getUUID();
		AABB area = Picture.area(scene);

		AreaLabel taken = label();
		AreaLabel kept = label();
		Path record = scene.server.getWorldPath(WRITES).resolve(taken.id() + ".done");
		atSafePoint(scene, () -> {
			AreaPlan plan = AreaHistory.planNote(scene.server, note, AreaRules.NONE);
			helper.assertTrue(plan.ready() && plan.counts().blocksChanged() == 10 && plan.counts().blocksTakenAway() == 1
					&& plan.counts().blocksLeft() == 0 && plan.counts().creatures() == 3,
					"nine cells, the bed's head outside, and who is gone or lies dying: " + plan.refusal() + " " + plan.counts());
			Picture before = Picture.of(scene);

			BreakingJournal journal = new BreakingJournal(5);
			BlockJournal.add(journal);
			AreaWritten atBlocks = plan.write(taken);
			BlockJournal.remove(journal);
			helper.assertTrue(atBlocks.refusal() == AreaRefusal.FAILED, "broken at the fifth block: " + atBlocks.refusal());
			before.requireSame(helper, Picture.of(scene), "after a fault at the fifth block");

			Consumer<EntityJoinLevelEvent> breaks = event -> {
				if (event.getEntity().getUUID().equals(stand.getUUID())) {
					throw new NoSuchMethodError("A test's listener breaks here");
				}
			};
			NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, breaks);
			Error atBeings = errorFrom(() -> plan.write(taken));
			NeoForge.EVENT_BUS.unregister(breaks);
			helper.assertTrue(atBeings != null, "an error among the creatures goes on to the game");
			before.requireSame(helper, Picture.of(scene), "after an error among the creatures");

			// the file of the write cannot be made: a folder stands in its place
			Path inTheWay = record.resolve("in_the_way");
			io(() -> Files.createDirectories(inTheWay));
			AreaWritten atRecord = plan.write(taken);
			io(() -> Files.delete(inTheWay));
			io(() -> Files.deleteIfExists(record));
			helper.assertTrue(atRecord.refusal() == AreaRefusal.FAILED, "the last step failed: " + atRecord.refusal());
			before.requireSame(helper, Picture.of(scene), "after a fault at the last step");

			AreaWritten written = plan.write(taken);
			helper.assertTrue(written.written() && Files.isRegularFile(record) && level.getBlockState(floor).is(Blocks.STONE)
					&& countOf(level, area, gone.getUUID()) == 1, "the same plan succeeds afterwards: " + written);
			helper.assertTrue(AreaHistory.takeBack(scene.server, taken.id()) && !Files.exists(record),
					"a write can be taken back in the same piece of work");
			before.requireSame(helper, Picture.of(scene), "after the write was taken back");

			AreaWritten again = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(kept);
			helper.assertTrue(again.written(), "and made again: " + again.refusal());
		}, () -> {
			helper.assertTrue(holds(level, chest, Items.DIAMOND, 3), "the chest is back with what was noted in it");
			helper.assertTrue(level.getBlockState(pillar.above()).is(Blocks.POLISHED_ANDESITE)
					&& level.getBlockState(floor).is(Blocks.STONE) && level.getBlockState(planks).isAir(), "the blocks are back");
			helper.assertTrue(level.getBlockState(button).is(Blocks.STONE_BUTTON)
					&& level.getBlockTicks().hasScheduledTick(button, Blocks.STONE_BUTTON),
					"the pressed button is about to come out again");
			helper.assertTrue(level.getBlockState(bedFoot).is(Blocks.RED_BED) && level.getBlockState(bedHead).is(Blocks.RED_BED)
					&& level.getPoiManager().getType(bedHead).isPresent(), "the bed is whole though its head lies outside");
			helper.assertTrue(level.getBlockState(fence).getValue(FenceBlock.EAST)
					&& level.getBlockState(fenceOutside).getValue(FenceBlock.WEST), "the fence joined the one built outside");
			helper.assertTrue(level.getBlockState(torch).isAir()
					&& level.getEntitiesOfClass(ItemEntity.class, area).stream().filter(item -> item.getItem().is(Items.TORCH))
							.count() == 1 && scene.itemsAround() == 1, "the torch fell, for its floor is gone; nothing else dropped");
			for (Entity being : List.of(gone, dying, stand)) {
				helper.assertTrue(countOf(level, area, being.getUUID()) == 1, being.getType() + " is back, once and alive");
			}
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(level.noBlockCollision(now, now.getBoundingBox())
					&& now.position().distanceTo(scene.at(2, 2, 1).getBottomCenter()) < 4.0,
					"the player stands beside the pillar that came back: " + now.position());
			undoTheWrite(scene, kept, chest, pillar, button, bedFoot, bedHead, floor, planks, fence, fenceOutside,
					List.of(gone.getUUID(), dying.getUUID(), stand.getUUID()));
		});
	}

	private static void undoTheWrite(WorldHistoryScene scene, AreaLabel write, BlockPos chest, BlockPos pillar,
			BlockPos button, BlockPos bedFoot, BlockPos bedHead, BlockPos floor, BlockPos planks, BlockPos fence,
			BlockPos fenceOutside, List<UUID> beings) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		atSafePoint(scene, () -> {
			helper.assertTrue(ours(AreaHistory.writes(scene.server)).equals(List.of(write.id())), "the write is listed");
			AreaPlan undo = AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE);
			helper.assertTrue(undo.counts().containersLeft() == 1, "the chest has something in it now: " + undo.counts());
			AreaWritten undone = undo.write(label());
			helper.assertTrue(undone.written() && undone.counts().blocksChanged() == 8, "undone: " + undone);
		}, () -> {
			helper.assertTrue(level.getBlockState(pillar).isAir() && level.getBlockState(pillar.above()).isAir()
					&& level.getBlockState(button).isAir() && level.getBlockState(bedFoot).isAir()
					&& level.getBlockState(bedHead).isAir() && level.getBlockState(fence).isAir()
					&& level.getBlockState(floor).is(Blocks.GOLD_BLOCK) && level.getBlockState(planks).is(Blocks.OAK_PLANKS),
					"what the write put is gone, what it took is back");
			helper.assertTrue(!level.getBlockState(fenceOutside).getValue(FenceBlock.WEST), "the fence outside let go");
			helper.assertTrue(holds(level, chest, Items.DIAMOND, 3), "the filled chest stays");
			for (UUID being : beings) {
				helper.assertTrue(countOf(level, Picture.area(scene), being) == 1, "who came back stays");
			}
			helper.assertTrue(ours(AreaHistory.writes(scene.server)).isEmpty()
					&& AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE).refusal() == AreaRefusal.UNKNOWN_ID,
					"a write is undone once");
			helper.succeed();
		});
	}

	@FunctionalInterface
	interface FileStep {
		void run() throws IOException;
	}

	static void io(FileStep step) {
		try {
			step.run();
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	// ---- after a crash

	// The place lies across two chunks. The crash is played as the disk leaves it: one chunk as it was before the write,
	// without its stamp, the other as the write left it and built on since. Then the start hook the game calls.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 4 * WAIT_TICKS, batch = BATCH + "crash")
	public static void aWriteCutInTwoByACrashIsFinishedAtTheNextStart(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos west = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 44));
		ChunkPos east = new ChunkPos(west.x + 1, west.z);
		tickets.holdChunk(west).holdChunk(east);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		AreaShape shape = new AreaShape(east.getBlockAt(0, y, 8), 4, 2, 2);
		whenLoaded(scene, shape, () -> writeAndCrash(scene, tickets, shape, west, east, y));
	}

	private static void writeAndCrash(WorldHistoryScene scene, GameTestChunkTickets tickets, AreaShape shape, ChunkPos west,
			ChunkPos east, int y) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		BlockPos chest = west.getBlockAt(14, y, 7);
		BlockPos doubleWest = west.getBlockAt(15, y, 8);
		BlockPos doubleEast = east.getBlockAt(0, y, 8);
		BlockPos stone = east.getBlockAt(2, y, 8);
		BlockPos built = east.getBlockAt(3, y, 8);
		AABB area = shape.bounds().inflate(2.0);
		scene.afterTest(() -> {
			for (BlockPos pos : List.of(chest, doubleWest, doubleEast, stone, built)) {
				Clearable.tryClear(level.getBlockEntity(pos));
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			level.getEntities((Entity) null, area, entity -> !(entity instanceof Player)).forEach(Entity::discard);
		});
		BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		fill(scene, chest, Items.EMERALD, 5);
		set(scene, doubleWest, half.setValue(ChestBlock.TYPE, ChestType.LEFT));
		set(scene, doubleEast, half.setValue(ChestBlock.TYPE, ChestType.RIGHT));
		set(scene, stone, Blocks.STONE.defaultBlockState());
		Pig inWest = pig(level, west.getBlockAt(14, y, 10).getBottomCenter());
		Pig inEast = pig(level, east.getBlockAt(2, y, 10).getBottomCenter());
		UUID note = note(scene, shape);
		air(scene, chest, doubleWest, doubleEast, stone);
		inWest.remove(Entity.RemovalReason.KILLED);
		inEast.remove(Entity.RemovalReason.KILLED);
		AreaLabel write = label();
		Path fresh = scene.server.getWorldPath(WRITES).resolve(write.id() + ".done");
		Path saved = scene.server.getWorldPath(WRITES).resolve(write.id() + ".dat");

		Runnable requireWhole = () -> {
			helper.assertTrue(holds(level, chest, Items.EMERALD, 5), "the chest is there with what was noted in it");
			helper.assertTrue(level.getBlockState(doubleWest).is(Blocks.CHEST)
					&& level.getBlockState(doubleWest).getValue(ChestBlock.TYPE) == ChestType.LEFT
					&& level.getBlockState(doubleEast).is(Blocks.CHEST)
					&& level.getBlockState(doubleEast).getValue(ChestBlock.TYPE) == ChestType.RIGHT,
					"both halves of the double chest are there");
			helper.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "the stone is there");
			helper.assertTrue(countOf(level, area, inWest.getUUID()) == 1 && countOf(level, area, inEast.getUUID()) == 1,
					"both pigs are there, once each");
		};
		atSafePoint(scene, () -> {
			AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(write);
			helper.assertTrue(written.written(), "the place is written: " + written.refusal());
		}, () -> {
			requireWhole.run();
			level.setBlockAndUpdate(built, Blocks.GOLD_BLOCK.defaultBlockState());

			air(scene, chest, doubleWest);
			level.getEntity(inWest.getUUID()).discard();
			level.getChunk(west.x, west.z).removeData(ModDataAttachmentTypes.HISTORY_AREA_SEQ);
			Supplier<AreaPlan> undo = () -> AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE);
			startAgain(scene, undo, () -> {
				requireWhole.run();
				helper.assertTrue(level.getBlockState(built).is(Blocks.GOLD_BLOCK),
						"what was built in the chunk that had been saved is left alone");
				helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "nothing dropped");
				helper.assertTrue(Files.isRegularFile(fresh) && !Files.exists(saved),
						"the file stays as it is until the world is known to be saved");

				tickets.release();
				scene.when(() -> settled(LoadedChunks.find(level, west.toLong()) == null
						&& LoadedChunks.find(level, east.toLong()) == null && !inMemory(level, inWest.getUUID())
						&& !inMemory(level, inEast.getUUID())), WAIT_TICKS, "both chunks unload",
						() -> startAgain(scene, undo, () -> {
							helper.assertTrue(Files.isRegularFile(saved) && !Files.exists(fresh)
									&& LoadedChunks.find(level, west.toLong()) == null,
									"the chunks on the disk carry the write: nothing is left to do, and none was loaded for it");
							helper.assertTrue(ours(AreaHistory.writes(scene.server)).equals(List.of(write.id())),
									"the write can still be undone");
							scene.when(() -> settled(AreaHistory.fetch(scene.server, write.id()) == AreaRefusal.NONE), WAIT_TICKS,
									"the place loads when it is asked for", () -> {
										requireWhole.run();
										helper.assertTrue(level.getBlockState(built).is(Blocks.GOLD_BLOCK), "as it was left");
										helper.succeed();
									});
						}));
			});
		});
	}

	/** The hook the game calls when a server is up; goes on when the writes of the last run have been looked through. */
	static void startAgain(WorldHistoryScene scene, Supplier<AreaPlan> plan, Runnable then) {
		HistoryRuntime.of(scene.server).areas.start();
		scene.helper.assertTrue(plan.get().refusal() == AreaRefusal.WRITE_IN_PROGRESS,
				"nothing is planned before the writes of the last run have been looked through");
		scene.when(() -> settled(plan.get().refusal() != AreaRefusal.WRITE_IN_PROGRESS), WAIT_TICKS,
				"the writes of the last run are looked through", then);
	}

	// chunks and files are read in real time, while the test server does not pace its ticks
	private static boolean settled(boolean done) {
		if (!done) {
			LockSupport.parkNanos(1_000_000L);
		}
		return done;
	}

	private static boolean inMemory(ServerLevel level, UUID uuid) {
		return ((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager().isLoaded(uuid);
	}

	// ---- filled containers

	// Written from the note's file, as after a restart. A container with something in it stays, whichever way the place is
	// written: at the write, and at its undo when somebody has used what came back. One that still stands keeps what is in
	// it now, a taken book included; the broken half of a double chest comes back to the half that stands.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "containers")
	public static void aContainerWithSomethingInItStays(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		whenLoaded(scene, shape, () -> leaveFilledContainers(scene, shape));
	}

	private static void leaveFilledContainers(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos noted = scene.at(1, 2, 1);
		BlockPos full = scene.at(3, 2, 1);
		BlockPos empty = scene.at(2, 2, 1);
		BlockPos left = scene.at(1, 2, 3);
		BlockPos right = scene.at(2, 2, 3);
		BlockPos broken = scene.at(1, 3, 2);
		BlockPos standing = scene.at(2, 3, 2);
		BlockPos lectern = scene.at(3, 2, 3);
		BlockPos furnace = scene.at(3, 2, 2);
		BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		set(scene, noted, Blocks.CHEST.defaultBlockState());
		fill(scene, noted, Items.DIAMOND, 5);
		set(scene, broken, half.setValue(ChestBlock.TYPE, ChestType.LEFT));
		set(scene, standing, half.setValue(ChestBlock.TYPE, ChestType.RIGHT));
		fill(scene, broken, Items.GOLDEN_APPLE, 2);
		fill(scene, standing, Items.APPLE, 4);
		set(scene, lectern, Blocks.LECTERN.defaultBlockState());
		placeBook(scene, lectern);
		UUID note = note(scene, shape);

		air(scene, noted);
		container(level, broken).clearContent();
		level.setBlockAndUpdate(broken, Blocks.AIR.defaultBlockState());
		fill(scene, standing, Items.APPLE, 1);
		helper.assertTrue(level.getBlockState(standing).getValue(ChestBlock.TYPE) == ChestType.SINGLE,
				"Fixture: the half that stands is a chest of its own");
		Clearable.tryClear(level.getBlockEntity(lectern));
		LecternBlock.resetBookState(null, level, lectern, level.getBlockState(lectern), false);
		set(scene, furnace, Blocks.FURNACE.defaultBlockState());
		((AbstractFurnaceBlockEntity) level.getBlockEntity(furnace))
				.setRecipeUsed(level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING).getFirst());
		set(scene, full, Blocks.BARREL.defaultBlockState());
		fill(scene, full, Items.GOLD_INGOT, 7);
		set(scene, empty, Blocks.BARREL.defaultBlockState());
		set(scene, left, half.setValue(ChestBlock.TYPE, ChestType.LEFT));
		set(scene, right, half.setValue(ChestBlock.TYPE, ChestType.RIGHT));
		fill(scene, right, Items.IRON_INGOT, 9);
		AreaLabel write = label();

		startAgain(scene, () -> AreaHistory.planNote(scene.server, note, AreaRules.NONE), () -> atSafePoint(scene, () -> {
			AreaPlan plan = AreaHistory.planNote(scene.server, note, AreaRules.NONE);
			helper.assertTrue(plan.ready() && plan.counts().blocksChanged() == 3 && plan.counts().containersLeft() == 5
					&& plan.counts().blocksLeft() == 6, "the noted chest and the broken half come, the empty barrel goes, five are"
					+ " filled, the lectern stands: " + plan.refusal() + " " + plan.counts());
			AreaWritten written = plan.write(write);
			helper.assertTrue(written.written(), "written: " + written.refusal());
		}, () -> {
			helper.assertTrue(holds(level, noted, Items.DIAMOND, 5), "the noted chest is back with its contents");
			helper.assertTrue(holds(level, full, Items.GOLD_INGOT, 7) && holds(level, right, Items.IRON_INGOT, 9)
					&& level.getBlockState(left).is(Blocks.CHEST), "the filled barrel and both halves of the filled chest stay");
			helper.assertTrue(level.getBlockState(empty).isAir() && scene.itemsAround() == 0, "the empty one went, nothing dropped");
			helper.assertTrue(level.getBlockState(broken).getValue(ChestBlock.TYPE) == ChestType.LEFT
					&& level.getBlockState(standing).getValue(ChestBlock.TYPE) == ChestType.RIGHT
					&& holds(level, broken, Items.GOLDEN_APPLE, 2) && holds(level, standing, Items.APPLE, 1),
					"the broken half is back with what it held and joins the other, which keeps what is in it now");
			helper.assertTrue(level.getBlockState(furnace).is(Blocks.FURNACE), "the furnace still owes experience and stays");
			placeBook(scene, lectern);
			container(level, noted).setItem(1, new ItemStack(Items.EMERALD));
			atSafePoint(scene, () -> {
				AreaWritten undone = AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE).write(label());
				helper.assertTrue(undone.written() && undone.counts().blocksChanged() == 1
						&& undone.counts().containersLeft() == 2, "undone but for the chest in use and the filled half: " + undone);
			}, () -> {
				helper.assertTrue(holds(level, noted, Items.DIAMOND, 5) && container(level, noted).getItem(1).is(Items.EMERALD),
						"the chest somebody uses stays with everything in it");
				helper.assertTrue(level.getBlockState(empty).is(Blocks.BARREL) && container(level, empty).isEmpty()
						&& holds(level, full, Items.GOLD_INGOT, 7) && holds(level, right, Items.IRON_INGOT, 9)
						&& holds(level, broken, Items.GOLDEN_APPLE, 2) && holds(level, standing, Items.APPLE, 1)
						&& scene.itemsAround() == 0, "the empty barrel is back, the filled ones were never touched");
				helper.succeed();
			});
		}));
	}

	/** Puts a book on a lectern as somebody with a book in their hand does; one that says it has a book takes none. */
	private static void placeBook(WorldHistoryScene scene, BlockPos lectern) {
		scene.helper.assertTrue(LecternBlock.tryPlaceBook(null, scene.level, lectern, scene.level.getBlockState(lectern),
				new ItemStack(Items.WRITABLE_BOOK)) && scene.level.getBlockEntity(lectern) instanceof LecternBlockEntity stand
				&& stand.hasBook(), "the lectern takes a book");
	}

	// ---- another power in between

	private static final List<BlockState> HEARD = new ArrayList<>();
	@Nullable private static BlockPos listenedTo;

	static {
		SilentBlocks.listen(SOURCE, (level, pos) -> {
			if (pos.equals(listenedTo)) {
				HEARD.add(level.getBlockState(pos));
			}
		});
	}

	// Two who write at once, the same request twice, a journal of another add-on, and a rewind of the whole world to a
	// moment before the write: then the write has not happened.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "between")
	public static void anotherPowerInTheSameTickOrAcrossTheWrite(GameTestHelper helper) {
		WorldHistoryScene scene = scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		whenLoaded(scene, shape, () -> writeBetweenOthers(scene, shape));
	}

	private static void writeBetweenOthers(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos pillar = scene.at(2, 2, 1);
		set(scene, pillar, Blocks.POLISHED_ANDESITE.defaultBlockState());
		Pig pig = pig(level, scene.at(2, 2, 2).getBottomCenter());
		UUID pigId = pig.getUUID();
		AABB area = Picture.area(scene);
		UUID note = note(scene, shape);
		set(scene, pillar, Blocks.GOLD_BLOCK.defaultBlockState());
		pig.remove(Entity.RemovalReason.KILLED);
		WholeWorldSession session = scene.open("area_history_between");
		scene.afterTest(() -> {
			listenedTo = null;
			HEARD.clear();
		});
		AreaLabel write = label();
		MinecraftServer server = scene.server;

		helper.runAfterDelay(1, () -> {
			AreaPlan first = AreaHistory.planNote(server, note, AreaRules.NONE);
			AreaPlan second = AreaHistory.planNote(server, note, AreaRules.NONE);
			helper.assertTrue(first.write(write).refusal() == AreaRefusal.NOT_AT_SAFE_POINT
					&& level.getBlockState(pillar).is(Blocks.GOLD_BLOCK), "a write waits for the safe point");
			listenedTo = pillar;
			AreaWritten[] later = new AreaWritten[1];
			atSafePoint(scene, () -> {
				helper.assertTrue(first.write(write).written(), "the first is written");
				helper.assertTrue(first.write(write).refusal() == AreaRefusal.ALREADY_WRITTEN
						&& second.write(write).refusal() == AreaRefusal.ALREADY_WRITTEN, "the same request again does nothing");
				helper.assertTrue(second.write(label()).refusal() == AreaRefusal.WRITE_IN_PROGRESS,
						"a second one waits, or the first could not be taken back");
				WorldHistory.runAtSafePoint(server, () -> later[0] = second.write(label()));
			}, () -> {
				helper.assertTrue(later[0] != null && later[0].refusal() == AreaRefusal.NOTHING_TO_CHANGE,
						"the second finds the place as it should be: " + later[0]);
				helper.assertTrue(level.getBlockState(pillar).is(Blocks.POLISHED_ANDESITE) && countOf(level, area, pigId) == 1
						&& ours(AreaHistory.writes(server)).equals(List.of(write.id())), "one write, one pig");
				helper.assertTrue(HEARD.equals(List.of(Blocks.GOLD_BLOCK.defaultBlockState())),
						"another add-on's journal heard of it once, with the old block still there: " + HEARD);
				scene.rewind(session, RewindRequest.EVERYTHING);
				helper.runAfterDelay(1, () -> {
					scene.rewound();
					helper.assertTrue(level.getBlockState(pillar).is(Blocks.GOLD_BLOCK) && countOf(level, area, pigId) == 0,
							"the world is as it was before the write");
					helper.assertTrue(ours(AreaHistory.writes(server)).isEmpty()
							&& AreaHistory.planUndo(server, write.id(), AreaRules.NONE).refusal() == AreaRefusal.UNKNOWN_ID,
							"which has not happened now");
					helper.assertTrue(AreaHistory.planNote(server, note, AreaRules.NONE).counts().creatures() == 1,
							"and the note is still good: the pig is gone again");
					helper.succeed();
				});
			});
		});
	}
}
