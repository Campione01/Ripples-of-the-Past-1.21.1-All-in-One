package rotp.core.gametest;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HistoryDoubles.Box;
import rotp.core.gametest.HistoryDoubles.BoxFault;
import rotp.core.gametest.HistoryDoubles.Creature;
import rotp.core.gametest.HistoryDoubles.CreatureFault;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * What another mod's block or creature keeps through a rewind when its saved data is not enough for it: the doubles of
 * {@link HistoryDoubles} fail in each way a real one can. Each whole-world rewind has a batch of its own.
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

	private static void failLater(WorldHistoryScene scene, WholeWorldSession session, boolean[] takenBack) {
		WorldHistory.runAtSafePoint(scene.server, () -> takenBack[0] = AtomicRollbackJournal.apply(List.of(
				session.prepareRewind(RewindRequest.EVERYTHING).asJournalEntry("test.history"),
				AtomicRollbackJournal.entry("test.later", () -> {
					throw new IllegalStateException("Injected history copy failure");
				}, () -> {}))).fullyRestored());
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
		StringBuilder text = new StringBuilder();
		for (int slot = 0; slot < items.getSlots(); slot++) {
			text.append(items.getStackInSlot(slot)).append(", ");
		}
		return text.append(fluids.getFluidInTank(0)).append(", ").append(energy.getEnergyStored()).toString();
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
