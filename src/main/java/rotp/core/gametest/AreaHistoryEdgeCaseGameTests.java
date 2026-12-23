package rotp.core.gametest;

import static rotp.core.gametest.AreaHistoryGameTests.WAIT_TICKS;
import static rotp.core.gametest.AreaHistoryGameTests.WRITES;
import static rotp.core.gametest.AreaHistoryGameTests.air;
import static rotp.core.gametest.AreaHistoryGameTests.atSafePoint;
import static rotp.core.gametest.AreaHistoryGameTests.container;
import static rotp.core.gametest.AreaHistoryGameTests.countOf;
import static rotp.core.gametest.AreaHistoryGameTests.errorFrom;
import static rotp.core.gametest.AreaHistoryGameTests.fill;
import static rotp.core.gametest.AreaHistoryGameTests.holds;
import static rotp.core.gametest.AreaHistoryGameTests.label;
import static rotp.core.gametest.AreaHistoryGameTests.note;
import static rotp.core.gametest.AreaHistoryGameTests.ours;
import static rotp.core.gametest.AreaHistoryGameTests.pig;
import static rotp.core.gametest.AreaHistoryGameTests.set;
import static rotp.core.gametest.AreaHistoryGameTests.startAgain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.AreaHistoryGameTests.Picture;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a write of a noted place leaves alone or does without, through the public entry: what there is only once, what a
 * crash has brought back, whatever another mod breaks or refuses, buildings where an old write was, a spot that is taken.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaHistoryEdgeCaseGameTests {
	private static final String BATCH = "jojo_ripples_area_history_edge_";
	private static final ResourceLocation DISC_STAND = JojoMod.resLoc("silver_chariot");
	private static final ResourceLocation PIG_STAND = JojoMod.resLoc("magicians_red");

	/** Where the code of another mod breaks with an error as soon as a block is written; null for nowhere. */
	@Nullable private static BlockPos breaksAt;

	static {
		SilentBlocks.listen(JojoMod.resLoc("gametest_area_history_edge"), (level, pos) -> {
			if (pos.equals(breaksAt)) {
				throw new NoSuchMethodError("A test's listener breaks here");
			}
		});
	}

	private AreaHistoryEdgeCaseGameTests() {}

	/** Runs the test in a scene with a floor and gives it the place around the middle, once that is loaded. */
	private static void inPlace(GameTestHelper helper, BiConsumer<WorldHistoryScene, AreaShape> test) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		AreaHistoryGameTests.whenLoaded(scene, shape, () -> {
			scene.floor(2);
			test.accept(scene, shape);
		});
	}

	private static void writeBack(WorldHistoryScene scene, UUID note, AreaLabel write, Runnable then) {
		atSafePoint(scene, () -> {
			AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(write);
			scene.helper.assertTrue(written.written(), "the place is written back: " + written);
		}, then);
	}

	/**
	 * The world is saved with all that earlier tests wrote at this place. A test that takes the stamps off its chunks begins
	 * with this, or the next start would make those writes again too.
	 */
	private static void settleEarlierWrites(WorldHistoryScene scene) {
		scene.level.getChunkSource().save(true);
		HistoryRuntime.of(scene.server).areas.stopped();
	}

	/** The chunks are as they were saved before the write, or by a game without this mod: they do not know of it. */
	private static void forgetStamps(WorldHistoryScene scene, AreaShape shape) {
		shape.chunks().forEach(chunk ->
				scene.level.getChunk(chunk.x, chunk.z).removeData(ModDataAttachmentTypes.HISTORY_AREA_SEQ));
	}

	private static Path file(WorldHistoryScene scene, AreaLabel write, String suffix) {
		return scene.server.getWorldPath(WRITES).resolve(write.id() + suffix);
	}

	// ---- what there is only once

	// Discs with the Stand of somebody they were taken from lie in a chest, in a box in that chest and in the hand of an
	// armour stand; a pig has a Stand. All of it is taken away, the pig's Stand on a disc too, and the rest is broken.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "once")
	public static void whatThereIsOnlyOnceIsNotBroughtTwice(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::takeTheStandsAway);
	}

	private static void takeTheStandsAway(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		StandHolders ledger = StandHolders.get(scene.server);
		List<String> earlier = ledger.discRecords();
		scene.afterTest(() -> ledger.discRecords().stream().filter(record -> !earlier.contains(record))
				.forEach(ledger::removeDiscRecord));
		helper.assertTrue(ledger.getOnDisc(PIG_STAND) == 0
				&& StandUniqueness.otherHolder(scene.server, PIG_STAND, null) == null, "Fixture: nobody has the pig's Stand");
		ServerPlayer taker = scene.player(0.5, 2.0, 0.5);
		BlockPos chest = scene.at(1, 2, 1);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(disc(taker), new ItemStack(Items.DIAMOND, 3))));
		container(level, chest).setItem(0, disc(taker));
		container(level, chest).setItem(1, box);
		container(level, chest).setItem(2, new ItemStack(Items.EMERALD, 5));
		ArmorStand stand = EntityType.ARMOR_STAND.create(level);
		stand.setPos(scene.at(3, 2, 2).getBottomCenter());
		stand.setItemSlot(EquipmentSlot.MAINHAND, disc(taker));
		stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STICK));
		level.addFreshEntity(stand);
		Pig pig = pig(level, scene.at(2, 2, 2).getBottomCenter());
		UUID pigId = pig.getUUID();
		PowerClass.STAND.attachGet(pig).setStand(JojoRegistries.DEFAULT_STANDS_REG.get(PIG_STAND));
		UUID note = note(scene, shape);

		ItemStack pigDisc = StandDiscItem.withStand(
				StandPowerTransitions.extract(PowerClass.STAND.get(pig), PIG_STAND).previous().orElseThrow());
		StandDiscItem.markPutOut(pig, pigDisc);
		// the discs from the chest and the armour stand are somewhere else from here on
		air(scene, chest);
		stand.remove(Entity.RemovalReason.KILLED);
		pig.remove(Entity.RemovalReason.KILLED);

		writeBack(scene, note, label(), () -> {
			BaseContainerBlockEntity back = container(level, chest);
			helper.assertTrue(back.getItem(0).isEmpty() && back.getItem(2).is(Items.EMERALD) && back.getItem(2).getCount() == 5,
					"the chest is back without the disc: " + back.getItem(0) + ", " + back.getItem(2));
			List<ItemStack> boxed = back.getItem(1).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
					.nonEmptyStream().toList();
			helper.assertTrue(boxed.size() == 1 && boxed.getFirst().is(Items.DIAMOND) && boxed.getFirst().getCount() == 3,
					"and so is the box in it: " + boxed);
			ArmorStand standing = (ArmorStand) level.getEntity(stand.getUUID());
			helper.assertTrue(standing.getMainHandItem().isEmpty() && standing.getOffhandItem().is(Items.STICK),
					"the armour stand is back without the disc: " + standing.getMainHandItem() + ", " + standing.getOffhandItem());
			helper.assertTrue(standOf(level, pigId) == null, "the pig is back without its Stand, which is on a disc");

			level.getEntity(pigId).remove(Entity.RemovalReason.KILLED);
			helper.assertTrue(StandDiscItem.giveStandFromDisc(taker, pigDisc), "Fixture: a player takes the Stand from the disc");
			writeBack(scene, note, label(), () -> {
				helper.assertTrue(standOf(level, pigId) == null, "the pig is back without its Stand, which a player has");

				level.getEntity(pigId).remove(Entity.RemovalReason.KILLED);
				helper.assertTrue(StandPowerTransitions.extract(PowerClass.STAND.get(taker), PIG_STAND).applied(),
						"Fixture: now nobody has it");
				writeBack(scene, note, label(), () -> {
					helper.assertTrue(PIG_STAND.equals(standOf(level, pigId)), "then the pig comes back with it");
					helper.succeed();
				});
			});
		});
	}

	private static ItemStack disc(LivingEntity takenFrom) {
		ItemStack disc = StandDiscItem.withStand(new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(DISC_STAND)));
		StandDiscItem.markPutOut(takenFrom, disc);
		return disc;
	}

	@Nullable
	private static ResourceLocation standOf(ServerLevel level, UUID user) {
		StandPower power = PowerClass.STAND.get((LivingEntity) level.getEntity(user));
		return power != null ? power.getStandInstance().map(StandInstance::getStandId).orElse(null) : null;
	}

	// ---- filled after a crash

	// Two containers were emptied right before the write, and the disk still has them full. What is in them after the
	// crash is nowhere else.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "full_again")
	public static void aContainerTheCrashHasFilledAgainStays(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::crashWithFullContainers);
	}

	private static void crashWithFullContainers(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		BlockPos noted = scene.at(1, 2, 1);
		BlockPos stone = scene.at(3, 2, 1);
		BlockPos builtLater = scene.at(2, 2, 3);
		settleEarlierWrites(scene);
		set(scene, noted, Blocks.CHEST.defaultBlockState());
		fill(scene, noted, Items.EMERALD, 5);
		set(scene, stone, Blocks.POLISHED_ANDESITE.defaultBlockState());
		UUID note = note(scene, shape);
		air(scene, noted, stone);
		set(scene, builtLater, Blocks.BARREL.defaultBlockState());
		AreaLabel write = label();
		writeBack(scene, note, write, () -> {
			helper.assertTrue(holds(level, noted, Items.EMERALD, 5) && level.getBlockState(builtLater).isAir(),
					"the noted chest is back and the empty barrel is gone");

			fill(scene, noted, Items.DIAMOND, 64);
			set(scene, builtLater, Blocks.BARREL.defaultBlockState());
			fill(scene, builtLater, Items.GOLD_INGOT, 7);
			air(scene, stone);
			forgetStamps(scene, shape);
			startAgain(scene, () -> AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE), () -> {
				helper.assertTrue(level.getBlockState(stone).is(Blocks.POLISHED_ANDESITE), "the write is finished");
				helper.assertTrue(holds(level, noted, Items.DIAMOND, 64) && holds(level, builtLater, Items.GOLD_INGOT, 7)
						&& scene.itemsAround() == 0, "both containers stay with what is in them");
				helper.succeed();
			});
		});
	}

	// ---- another mod's error

	// Another mod breaks with an error, not an exception, in the middle of the blocks. The game saves the world on its way
	// down, so nothing may be left of the write then; and the same error must not end the server at each of its starts.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "error")
	public static void anErrorLeavesNoHalfPlaceAndLetsTheServerStart(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::breakWithAnError);
	}

	private static void breakWithAnError(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		AABB area = Picture.area(scene);
		BlockPos low = scene.at(2, 2, 1);
		BlockPos high = low.above();
		settleEarlierWrites(scene);
		set(scene, low, Blocks.POLISHED_ANDESITE.defaultBlockState());
		set(scene, high, Blocks.POLISHED_ANDESITE.defaultBlockState());
		Pig pig = pig(level, scene.at(2, 2, 2).getBottomCenter());
		UUID note = note(scene, shape);
		air(scene, low, high);
		pig.remove(Entity.RemovalReason.KILLED);
		AreaLabel write = label();
		scene.afterTest(() -> breaksAt = null);
		atSafePoint(scene, () -> {
			AreaPlan plan = AreaHistory.planNote(scene.server, note, AreaRules.NONE);
			Picture before = Picture.of(scene);
			breaksAt = high;
			Error met = errorFrom(() -> plan.write(write));
			breaksAt = null;
			helper.assertTrue(met != null, "the error goes on to the game");
			before.requireSame(helper, Picture.of(scene), "after an error among the blocks");
			helper.assertTrue(!Files.exists(file(scene, write, ".done")) && ours(AreaHistory.writes(scene.server)).isEmpty(),
					"no record is left of the write");
			AreaWritten written = plan.write(write);
			helper.assertTrue(written.written(), "the same plan succeeds afterwards: " + written);
		}, () -> {
			helper.assertTrue(level.getBlockState(high).is(Blocks.POLISHED_ANDESITE) && countOf(level, area, pig.getUUID()) == 1
					&& Files.exists(file(scene, write, ".done")), "the place is written");

			air(scene, low, high);
			level.getEntity(pig.getUUID()).discard();
			forgetStamps(scene, shape);
			breaksAt = high;
			startAgain(scene, () -> AreaHistory.planNote(scene.server, note, AreaRules.NONE), () -> {
				breaksAt = null;
				helper.assertTrue(level.getBlockState(low).isAir() && level.getBlockState(high).isAir()
						&& countOf(level, area, pig.getUUID()) == 0, "the place is as the crash left it");
				helper.assertTrue(!Files.exists(file(scene, write, ".done")) && ours(AreaHistory.writes(scene.server)).isEmpty(),
						"no later start tries the write again");
				helper.succeed();
			});
		});
	}

	// ---- a write of long ago

	// The server stops in order. Then the world is played without this mod for a while, which takes the stamps off its
	// chunks, and people build where the write had been.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "settled")
	public static void aWriteTheWorldWasSavedWithIsNeverMadeAgain(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::stopInOrderAndBuild);
	}

	private static void stopInOrderAndBuild(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		BlockPos pillar = scene.at(2, 2, 1);
		BlockPos builtLater = scene.at(3, 2, 1);
		settleEarlierWrites(scene);
		set(scene, pillar, Blocks.POLISHED_ANDESITE.defaultBlockState());
		UUID note = note(scene, shape);
		air(scene, pillar);
		set(scene, builtLater, Blocks.GOLD_BLOCK.defaultBlockState());
		AreaLabel write = label();
		Path open = file(scene, write, ".done");
		Path settled = file(scene, write, ".dat");
		AreaRuntime areas = HistoryRuntime.of(scene.server).areas;
		boolean[] settledUnsaved = new boolean[1];
		atSafePoint(scene, () -> {
			AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(write);
			helper.assertTrue(written.written(), "the place is written back: " + written);
			// in the tick of the write none of its chunks is saved yet
			WorldHistory.runAtSafePoint(scene.server, () -> {
				areas.stopped();
				settledUnsaved[0] = Files.exists(settled);
			});
		}, () -> {
			helper.assertTrue(!settledUnsaved[0], "a write whose chunks were not saved has to be looked for at the next start");
			level.getChunkSource().save(true);
			areas.stopped();
			helper.assertTrue(Files.exists(settled) && !Files.exists(open), "one the world was saved with has not");

			forgetStamps(scene, shape);
			set(scene, pillar, Blocks.OAK_PLANKS.defaultBlockState());
			set(scene, builtLater, Blocks.OAK_PLANKS.defaultBlockState());
			startAgain(scene, () -> AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE), () -> {
				helper.assertTrue(level.getBlockState(pillar).is(Blocks.OAK_PLANKS)
						&& level.getBlockState(builtLater).is(Blocks.OAK_PLANKS), "what was built since stays");
				helper.succeed();
			});
		});
	}

	// ---- who is refused

	// Another mod does not let the minecart into the level, so whoever sat in it stays away too. The rest is written.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "refused")
	public static void whoIsRefusedIsLeftOutAndTheRestIsWritten(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::refuseTheMinecart);
	}

	private static void refuseTheMinecart(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		AABB area = Picture.area(scene);
		BlockPos pillar = scene.at(2, 2, 1);
		set(scene, pillar, Blocks.POLISHED_ANDESITE.defaultBlockState());
		Minecart cart = EntityType.MINECART.create(level);
		cart.setPos(scene.at(1, 2, 2).getBottomCenter());
		level.addFreshEntity(cart);
		Pig rider = pig(level, cart.position());
		helper.assertTrue(rider.startRiding(cart, true), "Fixture: a pig sits in the minecart");
		Pig walker = pig(level, scene.at(3, 2, 2).getBottomCenter());
		UUID note = note(scene, shape);
		air(scene, pillar);
		List.of(rider, cart, walker).forEach(entity -> entity.remove(Entity.RemovalReason.KILLED));
		Consumer<EntityJoinLevelEvent> refuse = event -> {
			if (event.getEntity().getUUID().equals(cart.getUUID())) {
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuse);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(refuse));
		AreaLabel write = label();
		atSafePoint(scene, () -> {
			AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(write);
			helper.assertTrue(written.written() && written.counts().creatures() == 1 && written.counts().creaturesLeft() == 2,
					"written without the minecart and its rider: " + written);
		}, () -> {
			helper.assertTrue(level.getBlockState(pillar).is(Blocks.POLISHED_ANDESITE)
					&& countOf(level, area, walker.getUUID()) == 1, "the block and the other pig are back");
			helper.assertTrue(countOf(level, area, cart.getUUID()) == 0 && countOf(level, area, rider.getUUID()) == 0,
					"the minecart and its rider are not");
			atSafePoint(scene, () -> {
				AreaWritten undone = AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE).write(label());
				helper.assertTrue(undone.written(), "such a write can be undone like any other: " + undone);
			}, () -> {
				helper.assertTrue(level.getBlockState(pillar).isAir(), "the block is gone again");
				helper.succeed();
			});
		});
	}

	// ---- a spot that is taken

	// Two item frames were noted and are gone. A new one hangs where one of them hung: the game would let one of the two
	// fall within seconds.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "hung_over")
	public static void nothingComesToHangWhereSomethingElseHangs(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::hangAnotherFrame);
	}

	private static void hangAnotherFrame(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		AABB area = Picture.area(scene);
		BlockPos taken = scene.at(1, 3, 2);
		BlockPos free = scene.at(3, 3, 2);
		set(scene, taken.north(), Blocks.STONE.defaultBlockState());
		set(scene, free.north(), Blocks.STONE.defaultBlockState());
		ItemFrame replaced = frame(level, taken, Items.DIAMOND);
		ItemFrame lost = frame(level, free, Items.GOLD_INGOT);
		UUID note = note(scene, shape);
		replaced.remove(Entity.RemovalReason.KILLED);
		lost.remove(Entity.RemovalReason.KILLED);
		ItemFrame hungSince = frame(level, taken, Items.EMERALD);
		atSafePoint(scene, () -> {
			AreaPlan plan = AreaHistory.planNote(scene.server, note, AreaRules.NONE);
			helper.assertTrue(plan.counts().creatures() == 1 && plan.counts().creaturesLeft() == 1,
					"one comes back, one does not, and that is known before: " + plan.counts());
			AreaWritten written = plan.write(label());
			helper.assertTrue(written.written(), "the place is written back: " + written);
		}, () -> {
			helper.assertTrue(hungSince.isAlive() && hungSince.survives() && hungSince.getItem().is(Items.EMERALD)
					&& countOf(level, area, replaced.getUUID()) == 0, "the new frame hangs alone where it was hung");
			helper.assertTrue(level.getEntity(lost.getUUID()) instanceof ItemFrame back && back.survives()
					&& back.getItem().is(Items.GOLD_INGOT), "the other one is back with what was in it");
			helper.assertTrue(scene.itemsAround() == 0, "nothing fell");
			helper.succeed();
		});
	}

	private static ItemFrame frame(ServerLevel level, BlockPos pos, Item item) {
		ItemFrame frame = new ItemFrame(level, pos, Direction.SOUTH);
		frame.setItem(new ItemStack(item), false);
		level.addFreshEntity(frame);
		return frame;
	}

	// ---- what a creature keeps for good

	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "weakness")
	public static void aWeaknessThatWasTakenAwayStaysAway(GameTestHelper helper) {
		inPlace(helper, AreaHistoryEdgeCaseGameTests::bringBackTheZombie);
	}

	private static void bringBackTheZombie(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		Zombie zombie = EntityType.ZOMBIE.create(level);
		zombie.setPos(scene.at(2, 2, 2).getBottomCenter());
		zombie.setNoAi(true);
		zombie.setPersistenceRequired();
		level.addFreshEntity(zombie);
		helper.assertTrue(EntityWeaknesses.setSuppression(zombie, CoreWeaknesses.ULTRAVIOLET, CoreWeaknesses.FULL),
				"Fixture: a zombie has this weakness, and it is taken away");
		Map<ResourceLocation, ResourceLocation> recorded = EntityWeaknesses.recorded(zombie);
		UUID note = note(scene, shape);
		zombie.remove(Entity.RemovalReason.KILLED);
		writeBack(scene, note, label(), () -> {
			LivingEntity back = (LivingEntity) level.getEntity(zombie.getUUID());
			helper.assertTrue(EntityWeaknesses.recorded(back).equals(recorded)
					&& CoreWeaknesses.isRemoved(back, CoreWeaknesses.ULTRAVIOLET),
					"it comes back without the weakness: " + EntityWeaknesses.recorded(back));
			helper.succeed();
		});
	}
}
