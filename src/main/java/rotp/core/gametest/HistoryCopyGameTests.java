package rotp.core.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.CopyWay;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.RangedMarkRequest;
import rotp.core.api.history.RangedMarkSession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldCopies.MadeEntity;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HistoryDoubles.Boss;
import rotp.core.gametest.HistoryDoubles.Box;
import rotp.core.gametest.HistoryDoubles.BoxFault;
import rotp.core.gametest.HistoryDoubles.BoxMenu;
import rotp.core.gametest.HistoryDoubles.Creature;
import rotp.core.gametest.HistoryDoubles.CreatureFault;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.copy.HistorySurvey.Way;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * What another mod's block or creature keeps through a rewind, and through {@link WorldCopies}, when its saved data is not
 * enough for it: the doubles of {@link HistoryDoubles} fail in each way a real one can. Each whole-world rewind has a batch
 * of its own.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HistoryCopyGameTests {
	private static final String BATCH = "jojo_ripples_history_copy_";
	private static final int HEAT = 7;
	private static final int MOOD = 3;

	private HistoryCopyGameTests() {}

	// Each kind of box stands twice: one is mined after the mark, the other is emptied and filled otherwise. A rewind that
	// fails leaves both as they are; the next one brings back what they held at the mark, and nothing twice.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "blocks")
	public static void boxesTheGameCannotReloadComeBackWithWhatTheyHeld(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		Map<BoxFault, BlockPos> mined = new EnumMap<>(BoxFault.class);
		Map<BoxFault, BlockPos> changed = new EnumMap<>(BoxFault.class);
		for (BoxFault fault : BoxFault.values()) {
			if (fault != BoxFault.NONE) {
				mined.put(fault, scene.at(mined.size(), 1, 0));
				changed.put(fault, scene.at(changed.size(), 1, 3));
				fill(level, mined.get(fault), fault);
				fill(level, changed.get(fault), fault);
			}
		}
		String marked = contents(level, mined.get(BoxFault.NEEDS_LEVEL));
		String[] live = new String[1];
		int[] dropped = new int[1];
		boolean[] takenBack = new boolean[1];
		WholeWorldSession session = scene.open("copy_blocks");

		helper.runAfterDelay(1, () -> {
			mined.values().forEach(pos -> level.destroyBlock(pos, false));
			changed.values().forEach(pos -> changeContents(level, pos));
			live[0] = contents(level, changed.get(BoxFault.NEEDS_LEVEL));
			dropped[0] = lying(scene);
			helper.assertTrue(dropped[0] == 8 * mined.size() && !live[0].equals(marked),
					"Fixture: the mined boxes spill their eight items each: " + dropped[0]);
		});
		helper.runAfterDelay(2, () -> failLater(scene, session, takenBack));
		helper.runAfterDelay(3, () -> {
			List<String> wrong = new ArrayList<>();
			mined.forEach((fault, pos) -> note(wrong, level.getBlockState(pos).isAir(), fault + " mined stands there"));
			changed.forEach((fault, pos) -> note(wrong, contents(level, pos).equals(live[0]) && box(level, pos).heat == 99,
					fault + " changed holds " + contents(level, pos) + ", heat " + box(level, pos).heat));
			helper.assertTrue(takenBack[0] && wrong.isEmpty() && lying(scene) == dropped[0],
					"a rewind that was taken back left its marks: " + wrong + ", live " + live[0] + ", items " + lying(scene));
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			RewindSummary summary = scene.rewound();
			List<String> wrong = new ArrayList<>();
			changed.forEach((fault, pos) -> note(wrong, contents(level, pos).equals(marked),
					fault + " changed holds " + contents(level, pos)));
			mined.forEach((fault, pos) -> note(wrong, contents(level, pos).equals(marked) && box(level, pos).heat == HEAT,
					fault + " mined holds " + contents(level, pos)));
			helper.assertTrue(wrong.isEmpty() && summary.blockEntitiesSkipped() == 0,
					"at the mark each held " + marked + ", heat " + HEAT + ": " + wrong + ", " + summary);
			helper.assertTrue(lying(scene) == 0, "what the mined boxes spilled is there twice: " + lying(scene));
			helper.succeed();
		});
	}

	// What stands in two places goes back in both, and each half finds the other when the game tells it that it is loaded.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "pairs")
	public static void pairsGoBackTogether(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(1);
		Map<BlockPos, BlockState> marked = new LinkedHashMap<>();
		BlockPos left = scene.at(0, 1, 0);
		BlockPos right = scene.at(1, 1, 0);
		marked.put(left, HistoryDoubles.box(BoxFault.NONE));
		marked.put(right, HistoryDoubles.box(BoxFault.NONE));
		BlockPos chest = scene.at(3, 1, 0);
		BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		marked.put(chest, half.setValue(ChestBlock.TYPE, ChestType.LEFT));
		marked.put(chest.east(), half.setValue(ChestBlock.TYPE, ChestType.RIGHT));
		BlockPos door = scene.at(0, 1, 3);
		marked.put(door, Blocks.IRON_DOOR.defaultBlockState());
		marked.put(door.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		BlockPos bed = scene.at(1, 1, 3);
		BlockState foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
		marked.put(bed, foot);
		marked.put(bed.east(), foot.setValue(BedBlock.PART, BedPart.HEAD));
		BlockPos piston = scene.at(4, 1, 3);
		marked.put(piston.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
		marked.put(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP)
				.setValue(PistonBaseBlock.EXTENDED, true));
		marked.put(piston.above(), Blocks.PISTON_HEAD.defaultBlockState().setValue(PistonHeadBlock.FACING, Direction.UP));
		marked.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
		((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		((Container) level.getBlockEntity(chest.east())).setItem(26, new ItemStack(Items.GOLD_INGOT, 3));
		WholeWorldSession session = scene.open("copy_pairs");

		helper.runAfterDelay(1, () -> marked.keySet().forEach(pos -> level.destroyBlock(pos, true)));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(marked.keySet().stream().allMatch(pos -> level.getBlockState(pos).isAir())
					&& lying(scene) > 0, "Fixture: not everything is broken");
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			List<String> wrong = new ArrayList<>();
			marked.forEach((pos, state) -> note(wrong, level.getBlockState(pos) == state,
					state + " is now " + level.getBlockState(pos)));
			helper.assertTrue(wrong.isEmpty(), "the pairs are not as at the mark: " + wrong);
			ItemStack diamonds = ((Container) level.getBlockEntity(chest)).getItem(0);
			ItemStack gold = ((Container) level.getBlockEntity(chest.east())).getItem(26);
			helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 5 && gold.is(Items.GOLD_INGOT)
					&& gold.getCount() == 3 && lying(scene) == 0,
					"both halves of the chest hold what they held, once: " + diamonds + ", " + gold + ", lying " + lying(scene));
			helper.assertTrue(box(level, left).partner == box(level, right) && box(level, right).partner == box(level, left),
					"a box was told that it is loaded before the one beside it stood");
			helper.succeed();
		});
	}

	// Each kind of creature lives twice: one is changed after the mark, the other is killed. A rewind that fails leaves
	// both as they are; the next one gives each back once, as it was. One its maker ended stays gone if the game never
	// saves it.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "creatures")
	public static void creaturesTheGameCannotReloadComeBackAsTheyWere(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		Map<CreatureFault, Creature> changed = new EnumMap<>(CreatureFault.class);
		Map<CreatureFault, Creature> killed = new EnumMap<>(CreatureFault.class);
		Map<UUID, String> marked = new LinkedHashMap<>();
		Map<UUID, String> live = new LinkedHashMap<>();
		for (CreatureFault fault : CreatureFault.values()) {
			changed.put(fault, creature(level, fault, scene.at(changed.size(), 2, 0)));
			killed.put(fault, creature(level, fault, scene.at(killed.size(), 2, 3)));
			marked.put(changed.get(fault).getUUID(), look(changed.get(fault)));
			marked.put(killed.get(fault).getUUID(), look(killed.get(fault)));
		}
		Creature ended = creature(level, CreatureFault.NEVER_SAVED, scene.at(4, 2, 4));
		boolean[] takenBack = new boolean[1];
		WholeWorldSession session = scene.open("copy_creatures");

		helper.runAfterDelay(1, () -> {
			for (Creature creature : changed.values()) {
				creature.setCustomName(Component.literal("live"));
				creature.setHealth(2.0F);
				creature.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				creature.removeEffect(MobEffects.DAMAGE_RESISTANCE);
				creature.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION));
				creature.setPos(creature.position().add(0.0, 1.0, 0.0));
				live.put(creature.getUUID(), look(creature));
			}
			for (Creature creature : killed.values()) {
				creature.kill();
				creature.remove(Entity.RemovalReason.KILLED);
			}
			ended.discard();
		});
		helper.runAfterDelay(2, () -> failLater(scene, session, takenBack));
		helper.runAfterDelay(3, () -> {
			List<String> wrong = new ArrayList<>();
			live.forEach((uuid, look) -> note(wrong, look(level.getEntity(uuid)).equals(look),
					look + " became " + look(level.getEntity(uuid))));
			killed.forEach((fault, creature) -> note(wrong, level.getEntity(creature.getUUID()) == null,
					fault + " killed lives again"));
			helper.assertTrue(takenBack[0] && wrong.isEmpty(), "a rewind that was taken back left its marks: " + wrong);
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		// a tick later: a creature that still thinks it is dead would be gone again
		helper.runAfterDelay(5, () -> {
			RewindSummary summary = scene.rewound();
			List<String> wrong = new ArrayList<>();
			marked.forEach((uuid, look) -> note(wrong, look(level.getEntity(uuid)).equals(look),
					look + " is " + look(level.getEntity(uuid))));
			for (CreatureFault fault : CreatureFault.values()) {
				Entity back = level.getEntity(killed.get(fault).getUUID());
				boolean itself = back == killed.get(fault) && ((Creature) back).mood == MOOD;
				note(wrong, itself == (fault != CreatureFault.FORGETS_MOOD), fault + " killed came back "
						+ (itself ? "as itself" : "made anew"));
				note(wrong, level.getEntities(HistoryDoubles.creature(fault), creature -> true).size() == 2,
						"not two of " + fault);
			}
			helper.assertTrue(wrong.isEmpty() && level.getEntity(ended.getUUID()) == null,
					"the creatures are not as at the mark: " + wrong + ", " + summary);
			helper.succeed();
		});
	}

	// In a chunk that is not loaded at the rewind nothing but the copy is at hand: what was seen from outside comes back
	// with the chunk, although the type cannot read it from its data.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "unloaded")
	public static void inAnUnloadedChunkTheyComeBackFromWhatWasSeen(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 33));
		tickets.holdChunk(chunk);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 2;
		BlockPos mined = chunk.getBlockAt(4, y, 4);
		BlockPos changed = chunk.getBlockAt(8, y, 4);
		fill(level, mined, BoxFault.SAVING_THROWS);
		fill(level, changed, BoxFault.FORGETS_CONTENTS);
		String marked = contents(level, mined);
		Creature creature = creature(level, CreatureFault.SAVING_THROWS, chunk.getBlockAt(8, y + 1, 8));
		UUID uuid = creature.getUUID();
		String look = look(creature);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(level, chunk, mined, changed));
		WholeWorldSession session = scene.open("copy_unloaded");

		helper.runAfterDelay(1, () -> {
			box(level, mined).clearContent();
			level.setBlock(mined, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			changeContents(level, changed);
			creature.setHealth(2.0F);
			tickets.release();
			scene.when(() -> LoadedChunks.find(level, chunk.toLong()) == null && creature.isRemoved(), 300,
					"the far chunk and its creature unload", () -> {
						scene.rewind(session, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> {
							helper.assertTrue(scene.rewound().chunksPatchedLater() == 1
									&& LoadedChunks.find(level, chunk.toLong()) == null, "the far chunk waits for its load");
							tickets.holdChunk(chunk);
							// what only a handler can take waits for the end of the tick
							helper.runAfterDelay(1, () -> {
								helper.assertTrue(contents(level, mined).equals(marked) && box(level, mined).heat == HEAT,
										"the mined box holds " + contents(level, mined) + " and not " + marked);
								helper.assertTrue(contents(level, changed).equals(marked),
										"the changed box holds " + contents(level, changed) + " and not " + marked);
								helper.assertTrue(look(level.getEntity(uuid)).equals(look),
										"the creature is " + look(level.getEntity(uuid)) + " and not " + look);
								helper.succeed();
							});
						});
					});
		});
	}

	// For an add-on with a history of its own: what it took goes back in one step, and that step can be taken back. The
	// session of a marked square names the same copies. Stored and read again a copy has no object any more.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "single")
	public static void singleCopiesGoBackInOneStepWithItsInverse(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos mined = scene.at(0, 1, 0);
		BlockPos changed = scene.at(1, 1, 0);
		BlockPos chest = scene.at(3, 1, 0);
		BlockPos built = scene.at(0, 1, 3);
		fill(level, mined, BoxFault.FORGETS_CONTENTS);
		fill(level, changed, BoxFault.SAVING_THROWS);
		fill(level, scene.at(2, 1, 3), BoxFault.FORGETS_CONTENTS);
		BlockState half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		level.setBlock(chest, half.setValue(ChestBlock.TYPE, ChestType.LEFT), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		level.setBlock(chest.east(), half.setValue(ChestBlock.TYPE, ChestType.RIGHT),
				Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		((Container) level.getBlockEntity(chest.east())).setItem(26, new ItemStack(Items.GOLD_INGOT, 3));
		String marked = contents(level, mined);
		RangedMarkSession session = WorldHistory.openRangedMark(level, new RangedMarkRequest(
				JojoMod.resLoc("gametest_single_copies"), null, new ChunkPos(mined), 1, 64, true)).session();
		scene.track(session);
		Map<BlockPos, BlockCopy> copies = take(level, mined, changed, chest, chest.east(), built);
		helper.assertTrue(copies.get(mined).way() == CopyWay.OBJECT && copies.get(chest).way() == CopyWay.WHOLE
				&& copies.get(built).data() == null, "each copy says how it was taken");

		for (BlockPos pos : List.of(mined, chest, chest.east())) {
			((Clearable) level.getBlockEntity(pos)).clearContent();
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		changeContents(level, changed);
		level.setBlockAndUpdate(built, Blocks.GOLD_BLOCK.defaultBlockState());
		String live = contents(level, changed);
		List<BlockCopy> named = session.changedCopies(level);
		helper.assertTrue(named.size() == copies.size() && named.stream().allMatch(copy -> copies.containsKey(copy.pos())
				&& copy.sameAs(copies.get(copy.pos()))), "the session names each changed block once, as it was: " + named.size());

		boolean takenBack = AtomicRollbackJournal.apply(List.of(
				WorldCopies.prepareBlocks(level, copies.values(), ProofItems.STAY).asJournalEntry("test.copies"),
				FAILS_LATER)).fullyRestored();
		helper.assertTrue(takenBack && level.getBlockState(mined).isAir() && level.getBlockState(chest).isAir()
				&& level.getBlockState(chest.east()).isAir() && level.getBlockState(built).is(Blocks.GOLD_BLOCK)
				&& contents(level, changed).equals(live), "a step that was taken back left its marks: "
						+ contents(level, changed));

		helper.assertTrue(WorldCopies.returnable(level, named, ProofItems.STAY).size() == named.size(), "all of them can go back");
		BlockRestore restore = putBack(helper, level, named, ProofItems.STAY);
		ItemStack gold = ((Container) level.getBlockEntity(chest.east())).getItem(26);
		helper.assertTrue(contents(level, mined).equals(marked) && box(level, mined).heat == HEAT
				&& contents(level, changed).equals(marked) && level.getBlockState(built).isAir()
				&& level.getBlockState(chest) == copies.get(chest).state() && gold.is(Items.GOLD_INGOT) && gold.getCount() == 3,
				"not as it was taken: " + contents(level, mined) + "; " + contents(level, changed) + "; " + gold);
		helper.assertTrue(restore.blocks() == 4 && restore.leftOut() == 0 && lying(scene) == 0,
				restore.blocks() + " blocks written, " + restore.leftOut() + " left out, " + lying(scene) + " items lie there");

		BlockCopy stored = BlockCopy.of(mined, copies.get(mined).state(), copies.get(mined).data());
		box(level, mined).clearContent();
		level.setBlock(mined, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		putBack(helper, level, List.of(stored), ProofItems.STAY);
		helper.assertTrue(stored.way() == CopyWay.PARTS && contents(level, mined).equals(marked),
				"a stored copy brings back what was seen from outside: " + contents(level, mined));

		BlockPos fire = scene.at(2, 1, 0);
		level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState());
		CampfireBlockEntity campfire = (CampfireBlockEntity) level.getBlockEntity(fire);
		campfire.placeFood(null, new ItemStack(Items.BEEF), 600);
		BlockCopy raw = WorldCopies.takeBlock(level, fire);
		CompoundTag rawData = raw.data().copy();
		boolean known = WorldCopies.takeBlock(level, fire, raw) == raw;
		CampfireBlockEntity.cookTick(level, fire, level.getBlockState(fire), campfire);

		HistoryDoubles.showsNoItems = true;
		try {
			helper.assertTrue(copies.get(changed).knowsContents() && copies.get(built).knowsContents() && raw.knowsContents()
					&& !WorldCopies.takeBlock(level, changed).knowsContents(), "what a box holds is known unless it can neither be "
							+ "saved nor looked into");
		}
		finally {
			HistoryDoubles.showsNoItems = false;
		}
		helper.assertTrue(known && raw.data().equals(rawData) && WorldCopies.takeBlock(level, fire, raw) != raw,
				"the copy of a campfire goes on cooking: " + raw.data());

		campfire.clearContent();
		campfire.placeFood(null, new ItemStack(Items.CHICKEN), 600);
		BlockCopy later = WorldCopies.takeBlock(level, fire);
		List<ItemStack> came = later.itemsBeyond(raw, level.registryAccess(), ProofItems.STAY);
		List<ItemStack> went = raw.itemsBeyond(later, level.registryAccess(), ProofItems.STAY);
		helper.assertTrue(came.size() == 1 && came.getFirst().is(Items.CHICKEN) && went.size() == 1
				&& went.getFirst().is(Items.BEEF), "what came into it: " + came + ", what went out of it: " + went);
		helper.succeed();
	}

	// A comparator behind the next block hears of a composter that came back, although another mod's block fails as it is
	// told; and a menu that never looks whether its box still stands there does not outlive it.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "single_around")
	public static void whatIsAroundARestoreHearsOfIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos composter = scene.at(1, 1, 0);
		BlockPos comparator = composter.east(2);
		BlockPos box = scene.at(1, 1, 3);
		level.setBlockAndUpdate(composter, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 5));
		level.setBlockAndUpdate(composter.west(), HistoryDoubles.box(BoxFault.NONE));
		level.setBlockAndUpdate(composter.east(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(comparator.below(), Blocks.STONE.defaultBlockState());
		fill(level, box, BoxFault.NONE);
		Collection<BlockCopy> before = take(level, composter, box).values();

		level.setBlock(composter, Blocks.COMPOSTER.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(comparator, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST),
				Block.UPDATE_CLIENTS);
		changeContents(level, box);
		ServerPlayer player = scene.player(1.5, 1.0, 4.5);
		BoxMenu menu = new BoxMenu(box(level, box));
		menu.setCarried(new ItemStack(Items.DIAMOND, 2));
		player.containerMenu = menu;
		helper.assertTrue(!level.getBlockTicks().hasScheduledTick(comparator, Blocks.COMPARATOR),
				"Fixture: the comparator waits for a tick already");

		HistoryDoubles.failsWhenTold = true;
		try {
			putBack(helper, level, before, ProofItems.STAY);
		}
		finally {
			HistoryDoubles.failsWhenTold = false;
		}
		helper.assertTrue(level.getBlockTicks().hasScheduledTick(comparator, Blocks.COMPARATOR),
				"the comparator behind the stone did not hear of the composter");
		helper.assertTrue(box(level, box) != menu.box && player.containerMenu == player.inventoryMenu
				&& player.getInventory().countItem(Items.DIAMOND) == 2, "the menu still shows a box that is gone, or what lay in it "
						+ "is lost: " + player.getInventory().countItem(Items.DIAMOND));

		player.containerMenu = new BoxMenu(box(level, box));
		player.containerMenu.setCarried(new ItemStack(Items.DIAMOND));
		WorldCopies.closeMenuOfAnotherMod(player);
		boolean closed = player.containerMenu == player.inventoryMenu;
		player.inventoryMenu.setCarried(new ItemStack(Items.DIAMOND));
		WorldCopies.closeMenuOfAnotherMod(player);
		helper.assertTrue(closed && player.getInventory().countItem(Items.DIAMOND) == 3
				&& player.inventoryMenu.getCarried().getCount() == 1, "another mod's menu stays open, or the game's own is closed");
		helper.succeed();
	}

	// An item proof against Stands is with whoever has it: a rewind neither takes it out of a box nor puts it into one, and
	// where the box itself goes, it lies there. A caller who takes everything back, the players' moves too, has it go with
	// the rest.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "proof_items")
	public static void proofItemsStayOrGoBackAsTheCallerSays(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(StandProofGameTests.bindTestTag(Items.ECHO_SHARD));
		ServerLevel level = scene.level;
		BlockPos box = scene.at(0, 1, 0);
		BlockPos chest = scene.at(3, 1, 0);
		BlockPos built = scene.at(0, 1, 3);
		fill(level, box, BoxFault.FORGETS_CONTENTS);
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		Collection<BlockCopy> before = take(level, box, chest, built).values();

		level.setBlockAndUpdate(built, Blocks.CHEST.defaultBlockState());
		((Container) level.getBlockEntity(built)).setItem(0, new ItemStack(Items.ECHO_SHARD));
		((Container) level.getBlockEntity(chest)).setItem(0, ItemStack.EMPTY);
		((Container) level.getBlockEntity(chest)).setItem(1, new ItemStack(Items.ECHO_SHARD));
		box(level, box).items.setStackInSlot(0, ItemStack.EMPTY);
		box(level, box).items.setStackInSlot(1, new ItemStack(Items.ECHO_SHARD));
		Collection<BlockCopy> between = take(level, box, chest).values();
		helper.assertTrue(WorldCopies.returnable(level, before, ProofItems.STAY).size() == 3
				&& WorldCopies.returnable(level, before, ProofItems.GO_BACK).size() == 3,
				"a proof item keeps a block from going back");

		putBack(helper, level, before, ProofItems.STAY);
		helper.assertTrue(count(level, box, Items.DIAMOND) == 5 && count(level, chest, Items.DIAMOND) == 5
				&& count(level, box, Items.ECHO_SHARD) == 1 && count(level, chest, Items.ECHO_SHARD) == 1,
				"a rewind moved a proof item: " + contents(level, box));
		helper.assertTrue(level.getBlockState(built).isAir() && lying(scene) == 1,
				"the new chest did not go, or what was in it does not lie there: " + lying(scene));
		level.getEntitiesOfClass(ItemEntity.class, new AABB(built).inflate(1)).forEach(Entity::discard);
		putBack(helper, level, before, ProofItems.GO_BACK);
		helper.assertTrue(count(level, box, Items.DIAMOND) == 5 && count(level, chest, Items.DIAMOND) == 5
				&& count(level, box, Items.ECHO_SHARD) == 0 && count(level, chest, Items.ECHO_SHARD) == 0
				&& lying(scene) == 0, "a proof item that came since is still there: " + contents(level, box));
		putBack(helper, level, between, ProofItems.STAY);
		helper.assertTrue(count(level, box, Items.DIAMOND) == 0 && count(level, chest, Items.DIAMOND) == 0
				&& count(level, box, Items.ECHO_SHARD) == 0 && count(level, chest, Items.ECHO_SHARD) == 0,
				"a rewind brought a proof item back that somebody has: " + contents(level, box));
		putBack(helper, level, between, ProofItems.GO_BACK);
		helper.assertTrue(count(level, box, Items.ECHO_SHARD) == 1 && count(level, chest, Items.ECHO_SHARD) == 1
				&& lying(scene) == 0, "a proof item did not go back with the rest: " + contents(level, box));

		// one that can only come back as itself still has in hand what others picked up since
		Creature creature = creature(level, CreatureFault.SAVING_THROWS, scene.at(4, 2, 3));
		creature.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.ECHO_SHARD));
		EntityCopy copy = WorldCopies.takeEntity(creature);
		creature.discard();
		boolean empty = WorldCopies.makeEntity(level, copy, ProofItems.STAY).entity() == creature
				&& creature.getOffhandItem().isEmpty() && creature.getMainHandItem().is(Items.IRON_SWORD);
		creature.discard();
		helper.assertTrue(empty && WorldCopies.makeEntity(level, copy, ProofItems.GO_BACK).entity() == creature
				&& creature.getOffhandItem().is(Items.ECHO_SHARD), "a creature came back with a proof item that somebody has, or "
						+ "without the one that goes back with it: " + empty + ", " + creature.getOffhandItem());
		helper.succeed();
	}

	// Where a box of another mod keeps such an item only its own data says. It stays where it lies now, whether it lay there
	// at the mark or not, and what the mark has in that slot comes back beside it. The data alone has to say so too: Return
	// to Zero and Mandom put blocks back from it.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "own_form")
	public static void proofItemsStayInABoxOfAnotherMod(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(StandProofGameTests.bindTestTag(Items.ECHO_SHARD));
		ServerLevel level = scene.level;
		BlockPos stayed = scene.at(0, 1, 0);
		BlockPos came = scene.at(2, 1, 0);
		BlockPos left = scene.at(4, 1, 0);
		BlockPos instead = scene.at(0, 1, 3);
		List<BlockPos> boxes = List.of(stayed, came, left, instead);
		boxes.forEach(pos -> fill(level, pos, BoxFault.NONE));
		String without = slots(box(level, came).items);
		box(level, stayed).items.setStackInSlot(1, new ItemStack(Items.ECHO_SHARD));
		box(level, left).items.setStackInSlot(1, new ItemStack(Items.ECHO_SHARD));
		String with = slots(box(level, stayed).items);
		Map<BlockPos, CompoundTag> marked = new LinkedHashMap<>();
		boxes.forEach(pos -> marked.put(pos, box(level, pos).saveWithFullMetadata(level.registryAccess())));
		WholeWorldSession session = scene.open("copy_own_form");

		helper.runAfterDelay(1, () -> {
			boxes.forEach(pos -> box(level, pos).items.setStackInSlot(0, ItemStack.EMPTY));
			box(level, came).items.setStackInSlot(1, new ItemStack(Items.ECHO_SHARD));
			box(level, left).items.setStackInSlot(1, ItemStack.EMPTY);
			box(level, instead).items.setStackInSlot(2, new ItemStack(Items.ECHO_SHARD));
			List<String> wrong = new ArrayList<>();
			marked.forEach((pos, image) -> {
				StandProofHistory.restoreSlots(image, box(level, pos).saveWithFullMetadata(level.registryAccess()),
						level.registryAccess());
				Box alone = (Box) BlockEntity.loadStatic(pos, level.getBlockState(pos), image, level.registryAccess());
				note(wrong, slots(alone.items).equals(pos == stayed || pos == came ? with : without),
						boxes.indexOf(pos) + ": " + slots(alone.items));
			});
			helper.assertTrue(wrong.isEmpty(), "the merged data says otherwise: " + wrong);
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			List<String> wrong = new ArrayList<>();
			boxes.forEach(pos -> note(wrong, slots(box(level, pos).items).equals(pos == left ? without : with),
					boxes.indexOf(pos) + ": " + slots(box(level, pos).items)));
			helper.assertTrue(wrong.isEmpty() && lying(scene) == 0, "not where it is now, or not as at the mark: " + wrong
					+ ", lying " + lying(scene));
			helper.succeed();
		});
	}

	// The add-ons hand in what a creature is now as the game saves it, and that does not name its kind. What lies in its pack
	// is in it all the same. Only one that names another kind is another carrier.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH + "own_form_unnamed")
	public static void aProofItemStaysInAPackThatDoesNotNameItsCarrier(GameTestHelper helper) {
		Runnable restoreTags = StandProofGameTests.bindTestTag(Items.ECHO_SHARD);
		try {
			HolderLookup.Provider registries = helper.getLevel().registryAccess();
			ItemStack diamonds = new ItemStack(Items.DIAMOND, 5);
			ItemStack shard = new ItemStack(Items.ECHO_SHARD);
			String marked = HistoryDoubles.NAMESPACE + ":carrier";
			String another = HistoryDoubles.NAMESPACE + ":another_carrier";
			List<String> wrong = new ArrayList<>();
			for (String now : new String[] {"", marked, another}) {
				for (boolean turned : new boolean[] {false, true}) {
					CompoundTag image = carrier(registries, marked, diamonds, ItemStack.EMPTY);
					CompoundTag current = carrier(registries, now, ItemStack.EMPTY, shard);
					List<ItemStack> over = new ArrayList<>();
					if (turned) {
						StandProofHistory.turnBack(image, current, registries, over);
					}
					else {
						StandProofHistory.restoreSlots(image, current, registries, over);
					}
					ItemStackHandler pack = new ItemStackHandler();
					pack.deserializeNBT(registries, image.getCompound("pack"));
					note(wrong, over.isEmpty() && ItemStack.matches(pack.getStackInSlot(0), diamonds)
							&& ItemStack.matches(pack.getStackInSlot(1), now.equals(another) ? ItemStack.EMPTY : shard),
							(turned ? "turnBack" : "restoreSlots") + ", now \"" + now + "\": " + slots(pack) + over);
				}
			}
			helper.assertTrue(wrong.isEmpty(), "a proof item is gone from whoever has it, or came to another: " + wrong);
		}
		finally {
			restoreTags.run();
		}
		helper.succeed();
	}

	/** The saved data of another mod's creature with a pack of its own; without a name it does not say what it is. */
	private static CompoundTag carrier(HolderLookup.Provider registries, String id, ItemStack... held) {
		ItemStackHandler pack = new ItemStackHandler(held.length);
		for (int slot = 0; slot < held.length; slot++) {
			pack.setStackInSlot(slot, held[slot].copy());
		}
		CompoundTag saved = new CompoundTag();
		if (!id.isEmpty()) {
			saved.putString("id", id);
		}
		saved.put("pack", pack.serializeNBT(registries));
		return saved;
	}

	// No saved data says what lies on a cursor or in the crafting grid. What somebody took out of a chest since the mark is
	// back in the chest only, and what somebody else held like that at the mark is not lost.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "cursor")
	public static void whatLiesOnACursorIsThereOnceAfterARewind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos chest = scene.at(0, 1, 0);
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
		ServerPlayer taker = scene.player(1.5, 1.0, 2.5);
		ServerPlayer thrower = scene.player(3.5, 1.0, 2.5);
		thrower.inventoryMenu.setCarried(new ItemStack(Items.EMERALD, 3));
		thrower.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.STICK, 2));
		boolean[] takenBack = new boolean[1];
		WholeWorldSession session = scene.open("copy_cursor");

		helper.runAfterDelay(1, () -> {
			taker.inventoryMenu.setCarried(((Container) level.getBlockEntity(chest)).removeItemNoUpdate(0));
			thrower.inventoryMenu.setCarried(ItemStack.EMPTY);
			thrower.inventoryMenu.getCraftSlots().setItem(0, ItemStack.EMPTY);
			failLater(scene, session, takenBack);
		});
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(takenBack[0] && count(level, chest, Items.DIAMOND) == 0 && held(scene, taker, Items.DIAMOND) == 5
					&& held(scene, thrower, Items.EMERALD) == 0 && lying(scene) == 0, "a rewind that was taken back left its marks: "
							+ held(scene, taker, Items.DIAMOND) + " diamonds, " + held(scene, thrower, Items.EMERALD) + " emeralds");
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			helper.assertTrue(count(level, chest, Items.DIAMOND) == 5 && held(scene, taker, Items.DIAMOND) == 0,
					"the diamonds of the chest are with whoever took them: " + held(scene, taker, Items.DIAMOND));
			helper.assertTrue(held(scene, thrower, Items.EMERALD) == 3 && held(scene, thrower, Items.STICK) == 2
					&& lying(scene) == 0, "what lay on the cursor and in the grid at the mark is gone or there twice: "
							+ held(scene, thrower, Items.EMERALD) + ", " + held(scene, thrower, Items.STICK));
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "single_creatures")
	public static void aSingleCreatureGoesBackToItsCopy(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		List<String> wrong = new ArrayList<>();
		for (CreatureFault fault : CreatureFault.values()) {
			Creature creature = creature(level, fault, scene.at(fault.ordinal(), 2, 0));
			String look = look(creature);
			EntityCopy copy = WorldCopies.takeEntity(creature);
			boolean readable = fault == CreatureFault.FORGETS_MOOD;
			note(wrong, copy.way() == (readable ? CopyWay.PARTS : CopyWay.OBJECT), fault + " was taken as " + copy.way());

			creature.setHealth(2.0F);
			creature.setCustomName(Component.literal("live"));
			creature.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			creature.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION));
			note(wrong, WorldCopies.load(creature, copy, ProofItems.STAY).isEmpty() && look(creature).equals(look),
					fault + " changed is " + look(creature));

			creature.kill();
			creature.remove(Entity.RemovalReason.KILLED);
			note(wrong, WorldCopies.canMake(level, copy) && creature.isRemoved(), fault + " killed cannot come back");
			MadeEntity made = WorldCopies.makeEntity(level, copy, ProofItems.STAY);
			if (made == null) {
				wrong.add(fault + " killed did not come back");
				continue;
			}
			note(wrong, made.over().isEmpty() && addedAgainstAll(made.entity()) && look(made.entity()).equals(look)
					&& (made.entity() == creature) != readable, fault + " killed came back as " + look(made.entity()));
			EntityCopy stored = EntityCopy.of(copy.data(), null);
			note(wrong, WorldCopies.canMake(level, stored) == (fault != CreatureFault.NEVER_SAVED),
					fault + " stored can come back: " + WorldCopies.canMake(level, stored));
		}
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 3));
		note(wrong, WorldCopies.takeEntity(pig).way() == CopyWay.WHOLE, "a pig is saved whole");
		note(wrong, WorldCopies.takeEntity(helper.makeMockPlayer(GameType.SURVIVAL)) == null, "a player is taken as an entity");
		helper.assertTrue(wrong.isEmpty(), wrong.toString());
		helper.succeed();
	}

	// Some bosses put the players near them on their bar while they read their data. One that is read only to be thrown away
	// takes them off it again, and it goes also where its own code fails at that.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "boss_bar")
	public static void aBossReadOnTrialLeavesNobodyOnItsBar(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Boss boss = HistoryDoubles.boss().create(scene.level);
		boss.setPos(scene.player(2.5, 2.0, 2.5).position());
		Boss.READ.clear();
		scene.afterTest(() -> {
			Boss.failsToLetGo = false;
			Boss.READ.clear();
		});

		EntityCopy copy = WorldCopies.takeEntity(boss);
		int proofs = Boss.READ.size();
		boolean comesBack = WorldCopies.canMake(scene.level, EntityCopy.of(copy.data(), null));
		helper.assertTrue(copy.way() == CopyWay.WHOLE && comesBack && proofs == 1 && Boss.READ.size() == 2,
				"the boss is taken as " + copy.way() + ", comes back: " + comesBack + ", was read " + proofs + " times, then "
						+ Boss.READ.size());
		long told = scene.sentToPlayers.stream().filter(ClientboundBossEventPacket.class::isInstance).count();
		helper.assertTrue(Boss.READ.stream().allMatch(read -> read.isRemoved() && read.bar.getPlayers().isEmpty()) && told == 4,
				"the player is left on a bar; they were told of bars " + told + " times, on and off for each of the two is 4");

		Boss.failsToLetGo = true;
		WorldCopies.canMake(scene.level, EntityCopy.of(copy.data(), null));
		helper.assertTrue(Boss.READ.size() == 3 && Boss.READ.getLast().isRemoved(), "one that fails to let go is still there");
		helper.succeed();
	}

	// Other bosses make their bar anew while they read their data. Whoever was on the old one, which would stay on their screen
	// for good, is on the new one. The boss is not told that they stop seeing it: its music may hang on that.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "boss_new_bar")
	public static void whoeverIsOnTheBarOfABossThatGoesBackIsOnItsNewOne(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		Boss boss = HistoryDoubles.newBarBoss().create(scene.level);
		boss.setPos(scene.at(3, 2, 3).getBottomCenter());

		// from the next tick on the chunks here are the player's
		helper.runAfterDelay(1, () -> {
			GameTestChunkSending.markSentAround(player);
			scene.level.addFreshEntity(boss);
			GameTestChunkSending.assertTracks(helper, player, boss, "the boss");
			ServerBossEvent before = boss.bar;
			helper.assertTrue(before.getPlayers().contains(player), "Fixture: the player is not on the boss's bar");
			int told = boss.toldOfWatchers;

			WorldCopies.load(boss, WorldCopies.takeEntity(boss), ProofItems.STAY);
			helper.assertTrue(boss.bar != before && before.getPlayers().isEmpty() && boss.bar.getPlayers().contains(player),
					"a new bar: " + (boss.bar != before) + ", on the old one: " + before.getPlayers() + ", on the new one: "
							+ boss.bar.getPlayers());
			helper.assertTrue(boss.toldOfWatchers == told, "the boss is told that somebody starts or stops seeing it");
			helper.succeed();
		});
	}

	// The game's own reading only adds to what is there: what a being got since its copy has to come off it, and nothing of
	// that may fall. Where its type leaves something alone for good, a new one takes its place and its rider's.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "single_creatures")
	public static void aBeingGivesUpWhatItGotSinceItsCopy(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		List<String> wrong = new ArrayList<>();
		Donkey donkey = helper.spawnWithNoFreeWill(EntityType.DONKEY, new BlockPos(1, 2, 1));
		donkey.getSlot(499).set(new ItemStack(Items.CHEST));
		donkey.getInventory().setItem(1, new ItemStack(Items.DIAMOND, 5));
		donkey.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
		donkey.setHealth(6.0F);
		EntityCopy copy = WorldCopies.takeEntity(donkey);
		donkey.equipSaddle(new ItemStack(Items.SADDLE), null);
		donkey.getInventory().setItem(1, ItemStack.EMPTY);
		donkey.getInventory().setItem(3, new ItemStack(Items.GOLD_INGOT, 3));
		donkey.removeAllEffects();
		donkey.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION));
		donkey.setHealth(15.0F);
		donkey.setCustomName(Component.literal("live"));
		donkey.addTag("live");
		donkey.getPersistentData().putBoolean("live", true);
		donkey.setLeashedTo(scene.player(2.5, 2.0, 1.5), true);
		boolean fits = WorldCopies.load(donkey, copy, ProofItems.STAY).isEmpty();
		CompoundTag now = WorldCopies.takeEntity(donkey).data();
		for (String name : List.of("Items", "SaddleItem", "active_effects", "Health", "CustomName", "Tags", "NeoForgeData",
				"leash")) {
			note(wrong, Objects.equals(now.get(name), copy.data().get(name)), "the donkey's " + name + " is " + now.get(name)
					+ " and not " + copy.data().get(name));
		}
		note(wrong, fits && !donkey.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(
				ResourceLocation.withDefaultNamespace("effect.speed")), "the donkey is still fast, or something did not fit into it");

		Creeper creeper = helper.spawnWithNoFreeWill(EntityType.CREEPER, new BlockPos(3, 2, 1));
		Pig rider = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 3, 1));
		rider.startRiding(creeper, true);
		EntityCopy calm = WorldCopies.takeEntity(creeper);
		creeper.ignite();
		MadeEntity back = WorldCopies.putBack(creeper, calm, ProofItems.STAY);
		note(wrong, creeper.isRemoved() && back.entity() instanceof Creeper other && !other.isIgnited()
				&& level.getEntity(creeper.getUUID()) == other && rider.getVehicle() == other, "the creeper goes on burning: "
						+ back.entity());
		note(wrong, WorldCopies.putBack(donkey, copy, ProofItems.STAY).entity() == donkey, "a donkey was replaced without need");

		// saved in stopped time, and free now
		rider.setNoAi(true);
		rider.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get(), false);
		EntityCopy stopped = WorldCopies.takeEntity(rider);
		rider.setNoAi(false);
		rider.removeData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get());
		WorldCopies.load(rider, stopped, ProofItems.STAY);
		note(wrong, !rider.isNoAi() && !rider.hasData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get()),
				"a pig has to stand still in a stop that is over");

		ChestBoat boat = new ChestBoat(level, scene.at(3, 2, 3).getX(), scene.at(3, 2, 3).getY(), scene.at(3, 2, 3).getZ());
		boat.setItem(0, new ItemStack(Items.EMERALD, 4));
		level.addFreshEntity(boat);
		EntityCopy laden = WorldCopies.takeEntity(boat);
		WorldCopies.takeOut(boat);
		note(wrong, boat.isRemoved() && lying(scene) == 0, "what is taken out lets " + lying(scene) + " items fall");
		MadeEntity again = WorldCopies.makeEntity(level, laden, ProofItems.STAY);
		note(wrong, level.addFreshEntity(again.entity()) && again.entity() instanceof ChestBoat made
				&& made.getItem(0).getCount() == 4, "the boat came back without what lay in it");
		helper.assertTrue(wrong.isEmpty(), wrong.toString());
		helper.succeed();
	}

	// A creature that only went through a portal is still there: it is found, and no second one is made for its copy.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "single_creatures")
	public static void aCreatureInAnotherDimensionIsNotMadeAgain(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerLevel nether = level.getServer().getLevel(Level.NETHER);
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
		EntityCopy copy = WorldCopies.takeEntity(pig);
		Entity there = pig.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100.0, 0.5), Vec3.ZERO, 0.0F, 0.0F,
				DimensionTransition.DO_NOTHING));
		try {
			helper.assertTrue(pig.isRemoved() && WorldCopies.findEntity(level.getServer(), copy) == there,
					"the pig in the Nether is not found: " + WorldCopies.findEntity(level.getServer(), copy));
			helper.assertTrue(WorldCopies.makeEntity(level, copy, ProofItems.STAY) == null && WorldCopies.canMake(level, copy),
					"a second pig is made while the first lives, or none could be made after it");
			for (Runnable elsewhere : List.<Runnable>of(() -> WorldCopies.load(there, copy, ProofItems.STAY),
					() -> WorldCopies.putBack(there, copy, ProofItems.STAY),
					() -> WorldCopies.makeEntity(nether, copy, ProofItems.STAY), () -> WorldCopies.canMake(nether, copy))) {
				boolean refused = false;
				try {
					elsewhere.run();
				}
				catch (IllegalArgumentException expected) {
					refused = true;
				}
				helper.assertTrue(refused, "the pig of the copy is put at its old place in the wrong dimension");
			}
		}
		finally {
			there.discard();
		}
		helper.succeed();
	}

	// A creature that left with its chunk is still stored there. If one that was made for its copy stays, that is the only one
	// from then on, whatever becomes of it. If the step is taken back in the same tick, the stored one is. A corpse part that
	// went back with the one that was made does not lie there a second time when the stored one's chunk loads.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "stored_creatures")
	public static void aStoredCreatureDoesNotComeBackBesideTheOneMadeForIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 36));
		tickets.holdChunk(chunk);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(level, chunk));
		scene.afterTest(StandProofGameTests.bindTestTag(StandProofGameTests.partItem()));
		int y = scene.at(0, 2, 0).getY();
		Pig replaced = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
		Pig stored = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
		Husk holder = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 2, 3));
		ItemStack part = StandProofGameTests.part("the husk's");
		holder.setItemSlot(EquipmentSlot.MAINHAND, part.copy());
		EntityCopy ofReplaced = WorldCopies.takeEntity(replaced);
		EntityCopy ofStored = WorldCopies.takeEntity(stored);
		EntityCopy ofHolder = WorldCopies.takeEntity(holder);
		replaced.setPos(chunk.getBlockAt(4, y, 8).getBottomCenter());
		stored.setPos(chunk.getBlockAt(10, y, 8).getBottomCenter());
		holder.setPos(chunk.getBlockAt(7, y, 8).getBottomCenter());
		helper.runAfterDelay(1, () -> {
			tickets.release();
			scene.when(() -> replaced.isRemoved() && stored.isRemoved(), 300, "the far chunk and the pigs in it unload", () -> {
				Entity takenBack = WorldCopies.makeEntity(level, ofStored, ProofItems.STAY).entity();
				Entity made = WorldCopies.makeEntity(level, ofReplaced, ProofItems.STAY).entity();
				Husk whole = (Husk) WorldCopies.makeEntity(level, ofHolder, ProofItems.GO_BACK).entity();
				helper.assertTrue(WorldCopies.addEntity(takenBack) && WorldCopies.addEntity(made) && WorldCopies.addEntity(whole),
						"the pigs or the husk are not back");
				WorldCopies.takeOut(takenBack);
				helper.runAfterDelay(1, () -> {
					made.discard();
					tickets.holdChunk(chunk);
					scene.when(() -> level.getEntity(stored.getUUID()) != null, 200,
							"the pig whose copy was taken back loads with its chunk", () -> {
								helper.assertTrue(level.getEntity(replaced.getUUID()) == null,
										"the stored pig is back although the one made for it was there since");
								helper.assertTrue(level.getEntity(holder.getUUID()) == whole
										&& ItemStack.matches(whole.getMainHandItem(), part), "the husk made for the stored one is "
												+ "not the only one, or without its part: " + whole.getMainHandItem());
								// what is laid down joins at once
								StandProofGameTests.assertLies(scene, chunk.getBlockAt(7, y, 8).getBottomCenter());
								helper.succeed();
							});
				});
			});
		});
	}

	// The table for whoever puts a pack together, through the command that writes it.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "survey")
	public static void theSurveyTellsHowEachTypeComesBack(GameTestHelper helper) throws Exception {
		CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack().withLevel(helper.getLevel())
				.withPosition(helper.absolutePos(new BlockPos(1, 2, 1)).getCenter()).withSuppressedOutput();
		int looked = source.getServer().getCommands().getDispatcher().execute(JojoMod.MOD_ID + " history_survey", source);
		Map<String, String[]> table = new HashMap<>();
		for (String line : Files.readAllLines(Path.of("logs/jojo-history-survey.tsv"))) {
			String[] cells = line.split("\t", -1);
			table.put(cells[0] + " " + cells[2], cells);
		}
		helper.assertTrue(looked == BuiltInRegistries.BLOCK_ENTITY_TYPE.size() + BuiltInRegistries.ENTITY_TYPE.size()
				&& table.size() == looked + 1, "not every type has its line: " + looked + ", " + table.size());
		Map<BoxFault, String> boxes = Map.of(BoxFault.NONE, "1", BoxFault.NEEDS_LEVEL, "1", BoxFault.FORGETS_CONTENTS, "2",
				BoxFault.SAVING_THROWS, "3", BoxFault.SAVES_NOTHING, "3", BoxFault.LOADING_THROWS, "3");
		Map<CreatureFault, String> creatures = Map.of(CreatureFault.SAVING_THROWS, "3", CreatureFault.LOADING_THROWS, "3",
				CreatureFault.NEVER_SAVED, "3");
		List<String> wrong = new ArrayList<>();
		boxes.forEach((fault, way) -> note(wrong,
				table.get("block " + BlockEntityType.getKey(HistoryDoubles.boxType(fault)))[3].startsWith(way), fault + " is not way " + way));
		creatures.forEach((fault, way) -> note(wrong,
				table.get("being " + EntityType.getKey(HistoryDoubles.creature(fault)))[3].startsWith(way), fault + " is not way " + way));
		// a type without a saved form is its maker's, and of a player none is made; every other trusted one has to be whole
		table.values().stream().filter(cells -> cells[4].equals("yes") && !cells[3].equals(Way.MAKER.text())
				&& !(cells[3].equals(Way.NONE.text()) && cells[2].equals("minecraft:player"))).forEach(cells -> note(wrong,
						cells[5].startsWith("whole") && cells[7].isEmpty(),
						cells[2] + " is trusted without reason: " + cells[5] + ", a new one lacks " + cells[7]));
		helper.assertTrue(wrong.isEmpty(), wrong.size() + " wrong, the first: " + wrong.stream().limit(4).toList());
		helper.succeed();
	}

	private static final AtomicRollbackJournal.Entry FAILS_LATER = AtomicRollbackJournal.entry("test.later", () -> {
		throw new IllegalStateException("Injected history copy failure");
	}, () -> {});

	/** In a level where a mod turns every newcomer away. */
	private static boolean addedAgainstAll(Entity being) {
		Consumer<EntityJoinLevelEvent> turnsAway = event -> event.setCanceled(true);
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, turnsAway);
		try {
			return WorldCopies.addEntity(being);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(turnsAway);
		}
	}

	private static void failLater(WorldHistoryScene scene, WholeWorldSession session, boolean[] takenBack) {
		WorldHistory.runAtSafePoint(scene.server, () -> takenBack[0] = AtomicRollbackJournal.apply(List.of(
				session.prepareRewind(RewindRequest.EVERYTHING).asJournalEntry("test.history"), FAILS_LATER)).fullyRestored());
	}

	private static Map<BlockPos, BlockCopy> take(ServerLevel level, BlockPos... positions) {
		Map<BlockPos, BlockCopy> copies = new LinkedHashMap<>();
		for (BlockPos pos : positions) {
			copies.put(pos, WorldCopies.takeBlock(level, pos));
		}
		return copies;
	}

	private static BlockRestore putBack(GameTestHelper helper, ServerLevel level, Collection<BlockCopy> copies,
			ProofItems proofItems) {
		BlockRestore restore = WorldCopies.prepareBlocks(level, copies, proofItems);
		helper.assertTrue(AtomicRollbackJournal.apply(List.of(restore.asJournalEntry("test.copies"))).applied(),
				"the copies do not go back");
		restore.commit();
		return restore;
	}

	private static int count(ServerLevel level, BlockPos pos, Item item) {
		IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
		int count = 0;
		for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
			count += items.getStackInSlot(slot).is(item) ? items.getStackInSlot(slot).getCount() : 0;
		}
		return count;
	}

	/** On the cursor and in the grid too. */
	private static int held(WorldHistoryScene scene, ServerPlayer before, Item item) {
		ServerPlayer player = scene.online(before.getUUID());
		List<ItemStack> loose = new ArrayList<>(player.inventoryMenu.getCraftSlots().getItems());
		loose.add(player.containerMenu.getCarried());
		return player.getInventory().countItem(item) + loose.stream().filter(stack -> stack.is(item))
				.mapToInt(ItemStack::getCount).sum();
	}

	/** The items that lie around: heaps beside each other may have become one. */
	private static int lying(WorldHistoryScene scene) {
		AABB box = new AABB(scene.at(-2, -2, -2).getCenter(), scene.at(7, 7, 7).getCenter());
		return scene.level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive).stream()
				.mapToInt(item -> item.getItem().getCount()).sum();
	}

	private static void note(List<String> wrong, boolean right, String what) {
		if (!right) {
			wrong.add(what);
		}
	}

	private static Box box(ServerLevel level, BlockPos pos) {
		return (Box) level.getBlockEntity(pos);
	}

	private static void fill(ServerLevel level, BlockPos pos, BoxFault fault) {
		level.setBlockAndUpdate(pos, HistoryDoubles.box(fault));
		Box box = box(level, pos);
		box.items.setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
		box.items.setStackInSlot(2, new ItemStack(Items.GOLD_INGOT, 3));
		box.tank.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		box.energy.receiveEnergy(40, false);
		box.heat = HEAT;
	}

	private static void changeContents(ServerLevel level, BlockPos pos) {
		Box box = box(level, pos);
		box.items.setStackInSlot(0, ItemStack.EMPTY);
		box.items.setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 2));
		box.tank.drain(400, IFluidHandler.FluidAction.EXECUTE);
		box.energy.receiveEnergy(20, false);
		box.heat = 99;
	}

	/** What anybody outside sees in the box that stands there. */
	private static String contents(ServerLevel level, BlockPos pos) {
		IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
		IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null);
		IEnergyStorage energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, null);
		if (items == null || fluids == null || energy == null) {
			return level.getBlockState(pos) + " without its handlers";
		}
		return slots(items) + fluids.getFluidInTank(0) + ", " + energy.getEnergyStored();
	}

	private static String slots(IItemHandler items) {
		StringBuilder text = new StringBuilder();
		for (int slot = 0; slot < items.getSlots(); slot++) {
			text.append(items.getStackInSlot(slot)).append(", ");
		}
		return text.toString();
	}

	private static Creature creature(ServerLevel level, CreatureFault fault, BlockPos pos) {
		Creature creature = HistoryDoubles.creature(fault).create(level);
		creature.setPos(pos.getBottomCenter());
		creature.setNoAi(true);
		creature.setNoGravity(true);
		creature.setPersistenceRequired();
		creature.setCustomName(Component.literal("marked"));
		creature.setHealth(7.0F);
		creature.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		creature.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
		creature.mood = MOOD;
		level.addFreshEntity(creature);
		return creature;
	}

	/** What anybody outside sees of a creature. */
	private static String look(Entity entity) {
		if (!(entity instanceof Creature creature)) {
			return String.valueOf(entity);
		}
		return creature.getCustomName().getString() + (creature.isAlive() ? " alive " : " dead ") + creature.getHealth() + ", "
				+ creature.getMainHandItem() + ", " + creature.getActiveEffects().stream()
						.map(effect -> effect.getEffect().getRegisteredName()).sorted().collect(Collectors.joining("+")) + " at "
				+ creature.position();
	}
}
