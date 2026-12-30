package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;

import rotp.core.api.history.MadeOf;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaOwnersGameTests.Maker;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.KnownItemState;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformOriginsGameTests {
	private static final String BATCH = "jojo_ripples_lifeform_origins_";
	private final WorldHistoryScene scene;
	private final Maker maker;
	private final ServerPlayer holder;
	private final AABB floor;
	private int size;
	private WholeWorldSession mark;

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "ground")
	public static void theWholeStackThrownDownAndGivenLifeComesBackOnce(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).play(true, false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "bag")
	public static void theMakerCannotGetBackTheDiamondTheHolderPickedUp(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, false).play(false, false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "record")
	public static void theLifeformRecordCannotReturnTheDiamondAgain(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, false).play(false, true);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "loose_record")
	public static void theMakersRecordPaysForTheStackThatWasAlreadyAlive(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, false).play(true, true);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "loose_kept")
	public static void theStackCannotLieBesideTheLifeformThatStays(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).keptStack(false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "marked_chest")
	public static void theMarkedDiamondInAChestGoesWithTheLifeform(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).keptStack(true);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "block_kept")
	public static void aBlockGivenLifeReturnsOnlyAfterZero(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).block(Blocks.GOLD_BLOCK, false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "block_reverted")
	public static void aBlockReturnedBeforeZeroStaysOnce(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).block(Blocks.GOLD_BLOCK, true);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "chest_kept")
	public static void aFullChestGivenLifeReturnsOnlyAfterZero(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).block(Blocks.CHEST, false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "chest_reverted")
	public static void aFullChestReturnedBeforeZeroStaysOnce(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).block(Blocks.CHEST, true);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "gene")
	public static void theGeneCopyGivesItsMaterialBackOnce(GameTestHelper helper) {
		GeneMaterialScene.play(helper);
	}

	private LifeformOriginsGameTests(GameTestHelper helper, boolean solo) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(1);
		maker = new Maker(scene, 0.5, 0.5);
		helper.onEachTick(maker::tick);
		holder = solo ? maker.player() : scene.player(4.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
	}

	private void play(boolean ground, boolean during) {
		size = ground ? 64 : 1;
		maker.player().setItemInHand(ground ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
				new ItemStack(Items.DIAMOND, size));
		if (ground) {
			scene.helper.assertTrue(maker.player().drop(true), "the stack must leave the bag");
			ItemEntity thrown = drops().getFirst();
			thrown.setDeltaMovement(Vec3.ZERO);
			thrown.setPos(scene.at(2, 2, 2).getBottomCenter());
		}
		count(ground ? size : 0, ground ? 0 : size, 0, 0);
		if (!during) mark = WorldHistorySquareGameTests.open(scene, ground ? "thrown" : "bag");
		scene.helper.runAfterDelay(2, () -> {
			ActionTarget target = ground ? new ActionTarget(drops().getFirst()) : ActionTarget.EMPTY;
			UUID bird = maker.giveLife(target, scene.at(2, 2, 2));
			scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "the chicken is born", () -> {
				count(0, 0, 0, size);
				if (during) mark = WorldHistorySquareGameTests.open(scene, "chicken");
				scene.helper.runAfterDelay(2, () -> {
					maker.takeLifeBack(bird);
					scene.when(() -> !drops().isEmpty(), 50, "the diamonds return", this::pickUp);
				});
			});
		});
	}

	private void keptStack(boolean inChest) {
		BlockPos at = scene.at(2, 2, 2);
		UUID tracker;
		if (inChest) {
			scene.level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
			holder.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND));
			maker.press("mark_item", new FriendlyByteBuf(Unpooled.buffer()));
			ItemStack marked = holder.getMainHandItem();
			var tracked = ItemTracking.getItemTracker(marked, scene.level);
			scene.helper.assertTrue(tracked != null, "the offhand diamond must be marked");
			tracker = tracked.trackerId;
			holder.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			Container chest = (Container) scene.level.getBlockEntity(at);
			chest.setItem(0, marked);
			tracked.setAtBlockPos(marked, at, scene.level, KnownItemState.BLOCK_HAS_ITEM,
					id -> ItemTracking.hasTrackerId(chest.getItem(0), id));
			scene.afterTest(() -> ItemTracking.getItemTracking(scene.level).stopTracking(tracker, scene.level));
		}
		else {
			tracker = null;
			holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 64));
			scene.helper.assertTrue(holder.drop(true), "throw all 64 diamonds");
			drops().getFirst().setDeltaMovement(Vec3.ZERO);
			drops().getFirst().setPos(at.getBottomCenter());
		}
		int expected = inChest ? 1 : 64;
		requireTotal(Items.DIAMOND, expected);
		mark = WorldHistorySquareGameTests.open(scene, inChest ? "marked_chest" : "kept_stack");
		scene.helper.runAfterDelay(2, () -> {
			UUID bird = maker.giveLife(inChest ? ActionTarget.EMPTY : new ActionTarget(drops().getFirst()),
					inChest ? at.above() : at, tracker);
			scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "a chicken", () -> {
				requireTotal(Items.DIAMOND, expected);
				zero(bird, () -> {
					int afterZero = total(Items.DIAMOND);
					scene.when(() -> drops().stream().noneMatch(ItemEntity::hasPickUpDelay), 50, "pickup delay", () -> {
						for (ItemEntity item : drops()) {
							holder.moveTo(item.position());
							item.playerTouch(holder);
							scene.helper.assertFalse(item.isAlive(), "pick up any stack put back before Revert");
						}
						revert(bird, () -> {
							requireTotal(Items.DIAMOND, expected);
							scene.helper.assertTrue(afterZero == expected && drops().stream()
									.mapToInt(item -> item.getItem().getCount()).sum() == expected,
									"the diamonds must come from Revert alone, total at zero " + afterZero);
							scene.helper.succeed();
						});
					});
				});
			});
		});
	}

	private void block(Block block, boolean firstRevert) {
		BlockPos from = scene.at(1, 2, 2);
		BlockPos to = scene.at(3, 2, 2);
		scene.level.setBlockAndUpdate(from, block.defaultBlockState());
		if (scene.level.getBlockEntity(from) instanceof Container chest) {
			for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.DIAMOND, 64));
			chest.setChanged();
		}
		Runnable countAll = () -> {
			requireTotal(block.asItem(), 1);
			requireTotal(Items.DIAMOND, block == Blocks.CHEST ? 27 * 64 : 0);
		};
		countAll.run();
		mark = WorldHistorySquareGameTests.open(scene, "made_from_block");
		scene.helper.runAfterDelay(2, () -> {
			UUID bird = maker.giveLife(new ActionTarget(from, Direction.UP), from);
			scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "a chicken from the block", () -> {
				scene.helper.assertTrue(scene.level.isEmptyBlock(from), "the entire block must go");
				countAll.run();
				scene.level.getEntity(bird).setPos(to.getBottomCenter());
				Runnable finish = () -> {
					countAll.run();
					scene.helper.assertTrue(scene.level.getBlockState(to).is(block), "the block must return where the chicken stood");
					scene.helper.succeed();
				};
				if (firstRevert) revert(bird, () -> {
					countAll.run();
					zero(null, finish);
				});
				else zero(bird, () -> {
					countAll.run();
					revert(bird, finish);
				});
			});
		});
	}

	private void zero(UUID keptBird, Runnable then) {
		RewindRequest request = RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot();
		scene.rewind(mark, keptBird == null ? request : request.leaving(keptBird));
		scene.helper.runAfterDelay(1, () -> {
			scene.rewound();
			scene.helper.assertTrue(keptBird == null || scene.level.getEntity(keptBird) instanceof Chicken,
					"the friendly chicken stays with the maker");
			then.run();
		});
	}

	private void revert(UUID bird, Runnable then) {
		maker.takeLifeBack(bird);
		scene.when(() -> scene.level.getEntity(bird) == null
				&& scene.level.getEntitiesOfClass(GETransformationEntity.class, floor).isEmpty(),
				50, "the shell turns back", () -> scene.helper.runAfterDelay(2, then));
	}

	private void requireTotal(Item item, int expected) {
		int actual = total(item);
		scene.helper.assertTrue(actual == expected, "found " + actual + " of " + item + ", expected " + expected);
	}

	private int total(Item item) {
		scene.helper.assertTrue(scene.level.getEntitiesOfClass(GETransformationEntity.class, floor).isEmpty(),
				"count only after the shell is gone");
		int total = holder.getInventory().countItem(item);
		if (holder != maker.player()) total += maker.player().getInventory().countItem(item);
		for (ItemEntity drop : scene.level.getEntitiesOfClass(ItemEntity.class, floor, Entity::isAlive)) {
			if (drop.getItem().is(item)) total += drop.getItem().getCount();
		}
		for (BlockPos pos : BlockPos.betweenClosed(scene.at(0, 2, 0), scene.at(4, 4, 4))) {
			if (scene.level.getBlockState(pos).getBlock().asItem() == item) total++;
			if (scene.level.getBlockEntity(pos) instanceof Container chest) total += chest.countItem(item);
		}
		for (var effect : maker.work()) {
			MadeOf source = effect.targetMadeOf();
			if (source == null) continue;
			if (source.block() != null && source.block().getBlock().asItem() == item) total++;
			if (source.item().is(item)) total += source.item().getCount();
			var data = source.entity() != null ? source.entity() : source.contents();
			if (data != null) {
				int[] inside = {0};
				BlockCopies.forEachStack(data, (tag, n) -> {
					if (ItemStack.parseOptional(scene.level.registryAccess(), tag).is(item)) inside[0] += n;
				});
				total += inside[0];
			}
		}
		return total;
	}

	private void pickUp() {
		scene.helper.runAfterDelay(2, () -> {
			count(size, 0, 0, 0);
			ItemEntity item = drops().getFirst();
			holder.moveTo(item.position());
			item.playerTouch(holder);
			count(0, 0, size, 0);
			scene.helper.runAfterDelay(2, () -> {
				scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
				scene.helper.runAfterDelay(1, () -> {
					scene.rewound();
					count(0, 0, size, 0);
					scene.helper.succeed();
				});
			});
		});
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, item -> item.isAlive() && item.getItem().is(Items.DIAMOND));
	}

	// Count at rest. A forming body shows just one diamond, even when it was made from a stack.
	private void count(int ground, int otherBag, int kept, int record) {
		List<GETransformationEntity> shells = scene.level.getEntitiesOfClass(GETransformationEntity.class, floor, Entity::isAlive);
		int held = 0;
		for (var effect : maker.work()) {
			MadeOf source = effect.targetMadeOf();
			if (source == null) continue;
			ItemStack stack = source.entity() == null ? source.item()
					: ItemStack.parseOptional(scene.level.registryAccess(), source.entity().getCompound("Item"));
			if (stack.is(Items.DIAMOND)) held += stack.getCount();
		}
		List<Integer> found = List.of(drops().stream().mapToInt(item -> item.getItem().getCount()).sum(),
				maker.player() == holder ? 0 : maker.player().getInventory().countItem(Items.DIAMOND),
				holder.getInventory().countItem(Items.DIAMOND), held, shells.size());
		List<Integer> expected = List.of(ground, otherBag, kept, record, 0);
		scene.helper.assertTrue(found.equals(expected), "ground, maker, holder, record, shells: " + found + ", expected " + expected);
	}
}
