package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.CopyWay;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HistoryDoubles.BoxFault;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Copies counted by the form of what is in them, and brought back without what is elsewhere. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemFormGameTests {
	private ItemFormGameTests() {}

	// Only what is named goes, loose or in a box: the box with just that in it goes before another, and what else lay in
	// a box that goes is handed over.
	@GameTest(template = "empty", timeoutTicks = 40, batch = "item_form_copies")
	public static void aCopyComesBackWithoutWhatIsElsewhere(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		BlockPos chest = scene.at(0, 1, 0);
		BlockPos jukebox = scene.at(2, 1, 0);
		BlockPos shelf = scene.at(0, 1, 2);
		BlockPos ofAnotherMod = scene.at(2, 1, 2);
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Container content = (Container) level.getBlockEntity(chest);
		content.setItem(0, new ItemStack(Items.DIAMOND, 40));
		content.setItem(3, box(new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.GOLD_INGOT, 3)));
		content.setItem(4, box(new ItemStack(Items.IRON_INGOT, 7)));
		level.setBlockAndUpdate(jukebox, Blocks.JUKEBOX.defaultBlockState());
		((JukeboxBlockEntity) level.getBlockEntity(jukebox)).setTheItem(new ItemStack(Items.MUSIC_DISC_CAT));
		level.setBlockAndUpdate(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState());
		((Container) level.getBlockEntity(shelf)).setItem(1, new ItemStack(Items.BOOK));
		((Container) level.getBlockEntity(shelf)).setItem(4, new ItemStack(Items.WRITABLE_BOOK));
		level.setBlockAndUpdate(ofAnotherMod, HistoryDoubles.box(BoxFault.FORGETS_CONTENTS));
		HistoryDoubles.Box foreign = (HistoryDoubles.Box) level.getBlockEntity(ofAnotherMod);
		foreign.items.setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
		foreign.items.setStackInSlot(2, new ItemStack(Items.GOLD_INGOT, 3));

		BlockCopy ofChest = WorldCopies.takeBlock(level, chest);
		BlockCopy inParts = WorldCopies.takeBlock(level, ofAnotherMod);
		Map<ItemForm, Long> counted = new HashMap<>();
		ofChest.forEachForm(level.registryAccess(), (form, count) -> counted.merge(form, count, Long::sum));
		helper.assertTrue(counted.equals(Map.of(form(Items.DIAMOND), 45L, form(Items.GOLD_INGOT), 3L, form(Items.IRON_INGOT), 7L,
				form(Items.SHULKER_BOX), 2L)) && inParts.way() != CopyWay.WHOLE, "what is in the chest: " + counted);

		List<ItemStack> over = new ArrayList<>();
		BlockCopy bothBoxesGone = ofChest.without(Map.of(form(Items.SHULKER_BOX), 2L, form(Items.GOLD_INGOT), 3L,
				form(Items.IRON_INGOT), 7L), level.registryAccess(), over);
		helper.assertTrue(over.size() == 1 && over.getFirst().is(Items.DIAMOND) && over.getFirst().getCount() == 5
				&& bothBoxesGone.data().getList("Items", 10).size() == 1 && ofChest.data().getList("Items", 10).size() == 3,
				"what was in a box that went beside what was wanted: " + over + ", left: " + bothBoxesGone.data());
		over.clear();

		List<BlockCopy> copies = List.of(
				ofChest.without(Map.of(form(Items.SHULKER_BOX), 1L, form(Items.IRON_INGOT), 7L, form(Items.DIAMOND), 38L,
						form(Items.GOLD_INGOT), 1L, form(Items.EMERALD), 9L), level.registryAccess(), over),
				WorldCopies.takeBlock(level, jukebox).without(Map.of(form(Items.MUSIC_DISC_CAT), 1L), level.registryAccess(), over),
				WorldCopies.takeBlock(level, shelf).without(Map.of(form(Items.BOOK), 1L), level.registryAccess(), over),
				inParts.without(Map.of(form(Items.DIAMOND), 4L, form(Items.GOLD_INGOT), 3L), level.registryAccess(), over));
		for (BlockPos pos : List.of(chest, jukebox, shelf, ofAnotherMod)) {
			((Clearable) level.getBlockEntity(pos)).clearContent();
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		BlockRestore restore = WorldCopies.prepareBlocks(level, copies, ProofItems.STAY);
		helper.assertTrue(AtomicRollbackJournal.apply(List.of(restore.asJournalEntry("test.item_forms"))).applied(),
				"the copies do not go back");
		restore.commit();

		content = (Container) level.getBlockEntity(chest);
		helper.assertTrue(over.isEmpty() && content.getItem(0).is(Items.DIAMOND) && content.getItem(0).getCount() == 2
				&& ItemStack.matches(content.getItem(3), box(new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.GOLD_INGOT, 2)))
				&& content.getItem(4).isEmpty(), "the chest: " + content.getItem(0) + ", " + content.getItem(3).getComponentsPatch()
						+ ", " + content.getItem(4) + ", over: " + over);
		helper.assertTrue(!level.getBlockState(jukebox).getValue(JukeboxBlock.HAS_RECORD)
				&& ((JukeboxBlockEntity) level.getBlockEntity(jukebox)).getTheItem().isEmpty()
				&& !level.getBlockState(shelf).getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(1))
				&& level.getBlockState(shelf).getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(4))
				&& ((Container) level.getBlockEntity(shelf)).getItem(4).is(Items.WRITABLE_BOOK),
				"the jukebox and the shelf show what is in them: " + level.getBlockState(jukebox) + ", " + level.getBlockState(shelf));
		foreign = (HistoryDoubles.Box) level.getBlockEntity(ofAnotherMod);
		helper.assertTrue(foreign.items.getStackInSlot(0).getCount() == 1 && foreign.items.getStackInSlot(2).isEmpty(),
				"the other mod's box: " + foreign.items.getStackInSlot(0) + ", " + foreign.items.getStackInSlot(2));

		ItemEntity lying = new ItemEntity(level, chest.getX() + 0.5, chest.getY() + 2, chest.getZ() + 0.5,
				new ItemStack(Items.EMERALD, 10));
		EntityCopy emeralds = WorldCopies.takeEntity(lying);
		EntityCopy less = emeralds.without(Map.of(form(Items.EMERALD), 4L), level.registryAccess(), over);
		helper.assertTrue(less != null && less.data().getCompound("Item").getInt("count") == 6
				&& emeralds.without(Map.of(form(Items.EMERALD), 10L), level.registryAccess(), over) == null,
				"nothing is left of a lying item that is elsewhere: " + (less != null ? less.data() : null));
		helper.assertTrue(form(Items.IRON_PICKAXE).standsFor(new ItemForm(Items.IRON_PICKAXE,
				DataComponentPatch.builder().set(DataComponents.DAMAGE, 7).build()))
				&& !form(Items.DIAMOND).standsFor(form(Items.EMERALD)), "a used tool stands for the same tool");
		helper.succeed();
	}

	private static ItemForm form(Item item) {
		return new ItemForm(item, DataComponentPatch.EMPTY);
	}

	private static ItemStack box(ItemStack... content) {
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(content)));
		return box;
	}
}
