package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaOwnersGameTests.Maker;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformContentsGameTests {
	private static final String BATCH = "jojo_ripples_lifeform_contents_";
	private final WorldHistoryScene scene;
	private final Maker maker;
	private final AABB floor;

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "books_and_record")
	public static void revertCannotGiveBackTheBooksOrTheRecordTwice(GameTestHelper helper) {
		new LifeformContentsGameTests(helper).booksAndRecord();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "burning_maker")
	public static void aBurningMakerCanStillTurnTheFormingChestBack(GameTestHelper helper) {
		new LifeformContentsGameTests(helper).burningMaker();
	}

	private LifeformContentsGameTests(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(1);
		maker = new Maker(scene, 0.5, 0.5);
		helper.onEachTick(maker::tick);
	}

	private void booksAndRecord() {
		BlockPos shelf = scene.at(1, 2, 2);
		BlockPos box = scene.at(3, 2, 2);
		scene.level.setBlockAndUpdate(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState());
		scene.level.setBlockAndUpdate(box, Blocks.JUKEBOX.defaultBlockState());
		var enchantments = scene.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		ItemStack first = new ItemStack(Items.ENCHANTED_BOOK);
		first.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING), 3);
		ItemStack second = new ItemStack(Items.ENCHANTED_BOOK);
		second.enchant(enchantments.getOrThrow(Enchantments.MENDING), 1);
		container(shelf).setItem(1, first.copy());
		container(shelf).setItem(4, second.copy());
		container(box).setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
		checkStates(shelf, box);
		UUID books = giveLife(shelf);
		UUID record = giveLife(box);
		scene.when(() -> scene.level.getEntity(books) instanceof Chicken && scene.level.getEntity(record) instanceof Chicken,
				120, "both chickens are born", () -> {
					for (ItemEntity drop : drops()) {
						drop.setNoPickUpDelay();
						AreaOwnersGameTests.goInside(maker.player(), drop.blockPosition(), () -> drop.playerTouch(maker.player()));
						scene.helper.assertFalse(drop.isAlive(), "pick up what came out at creation");
					}
					var bag = maker.player().getInventory();
					scene.helper.assertTrue(bag.countItem(Items.ENCHANTED_BOOK) == 2 && bag.countItem(Items.MUSIC_DISC_CAT) == 1,
							"the books and the disc came out at removal");
					scene.level.getEntity(books).setPos(shelf.getBottomCenter());
					scene.level.getEntity(record).setPos(box.getBottomCenter());
					maker.takeLifeBack(books);
					maker.takeLifeBack(record);
					afterRevert(() -> {
						checkStates(shelf, box);
						int a = copies(first, container(shelf));
						int b = copies(second, container(shelf));
						int discs = total(Items.MUSIC_DISC_CAT);
						scene.helper.assertTrue(container(shelf).isEmpty() && container(box).isEmpty()
								&& a == 1 && b == 1 && total(Items.ENCHANTED_BOOK) == 2 && discs == 1,
								"after pickup and Revert, Unbreaking books " + a + ", Mending books " + b + ", records " + discs);
						scene.helper.succeed();
					});
				});
	}

	private void checkStates(BlockPos shelf, BlockPos box) {
		var books = scene.level.getBlockState(shelf);
		var jukebox = scene.level.getBlockState(box);
		scene.helper.assertTrue(books.is(Blocks.CHISELED_BOOKSHELF) && jukebox.is(Blocks.JUKEBOX),
				"the bookshelf and jukebox must stand in their places");
		for (int slot = 0; slot < 6; slot++) {
			boolean occupied = !container(shelf).getItem(slot).isEmpty();
			scene.helper.assertTrue(books.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(slot)) == occupied,
					"the bookshelf must show what is in slot " + slot);
		}
		scene.helper.assertTrue(jukebox.getValue(JukeboxBlock.HAS_RECORD) == !container(box).isEmpty(),
				"the jukebox must show whether it holds the record");
	}

	private int copies(ItemStack book, Container shelf) {
		int found = 0;
		for (Container inventory : List.of(shelf, maker.player().getInventory())) {
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (ItemStack.isSameItemSameComponents(stack, book)) found += stack.getCount();
			}
		}
		return found;
	}

	private void burningMaker() {
		BlockPos at = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
		Container chest = container(at);
		for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.DIAMOND, 64));
		chest.setChanged();
		UUID bird = giveLife(at);
		UUID shell = maker.work().getFirst().getTargetUUID();
		maker.player().igniteForSeconds(5);
		scene.helper.assertTrue(maker.player().isOnFire() && scene.level.getEntity(shell) instanceof GETransformationEntity
				&& scene.level.getEntity(bird) == null, "the maker burns while the chicken is still forming");
		maker.takeLifeBack(shell);
		afterRevert(() -> {
			int chests = total(Items.CHEST);
			int diamonds = total(Items.DIAMOND);
			scene.helper.assertTrue(scene.level.getEntity(bird) == null && chests == 1 && diamonds == 27 * 64,
					"Revert before birth left " + chests + " chests and " + diamonds + " diamonds");
			scene.helper.succeed();
		});
	}

	private UUID giveLife(BlockPos at) {
		UUID bird = maker.giveLife(new ActionTarget(at, Direction.UP), at);
		scene.helper.assertTrue(scene.level.isEmptyBlock(at), "the block must go into the lifeform");
		return bird;
	}

	private void afterRevert(Runnable then) {
		scene.when(() -> scene.level.getEntitiesOfClass(GETransformationEntity.class, floor).isEmpty()
				&& scene.level.getEntitiesOfClass(Chicken.class, floor).isEmpty(), 50, "the shells turn back",
				() -> scene.helper.runAfterDelay(2, then));
	}

	private Container container(BlockPos pos) {
		return (Container) scene.level.getBlockEntity(pos);
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, Entity::isAlive);
	}

	private int total(Item item) {
		int total = maker.player().getInventory().countItem(item);
		for (ItemEntity drop : drops()) {
			if (drop.getItem().is(item)) total += drop.getItem().getCount();
		}
		for (BlockPos pos : BlockPos.betweenClosed(scene.at(0, 2, 0), scene.at(4, 4, 4))) {
			if (scene.level.getBlockState(pos).getBlock().asItem() == item) total++;
			if (scene.level.getBlockEntity(pos) instanceof Container contents) total += contents.countItem(item);
		}
		return total;
	}
}
