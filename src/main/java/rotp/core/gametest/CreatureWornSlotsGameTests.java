package rotp.core.gametest;

import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.creature.FollowerMenu;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A slot an add-on registers for what a follower wears (CreatureWornSlots), on its owner's panel. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureWornSlotsGameTests {
	private static final String BATCH = "creature_worn_slots";
	private static final int HOTBAR = 0;

	private CreatureWornSlotsGameTests() {}

	private static int pumpkins(Container container) {
		return container.countItem(Items.CARVED_PUMPKIN);
	}

	private static FollowerMenu open(GameTestHelper helper, CreatureScene.TestPlayer owner, Wolf wolf) {
		helper.assertTrue(CreaturePanels.open(owner, wolf) && owner.containerMenu instanceof FollowerMenu,
				"WORN premise: the panel did not open");
		return (FollowerMenu) owner.containerMenu;
	}

	private static void click(FollowerMenu menu, CreatureScene.TestPlayer owner, int slot, int button, ClickType type) {
		menu.clicked(slot, button, type, owner);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void everyWayOfMovingAWornItemKeepsTheCount(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 391);
		CreatureScene.TestPlayer owner = scene.player("WornOwner", scene.at(0, 0));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, true);
		wolf.addTag(CreatureScene.WORN_TAG);
		FollowerMenu menu = open(helper, owner, wolf);
		helper.assertTrue(menu.wornSlots().size() == 1 && owner.clientMenu instanceof FollowerMenu copy
				&& copy.wornSlots().size() == 1 && copy.slots.size() == menu.slots.size(),
				"WORN: the panel, or the client's copy of it, has no slot for what the creature wears");
		int worn = menu.wornSlots().getFirst().index;
		owner.getInventory().setItem(9, new ItemStack(Items.CARVED_PUMPKIN, 3));

		click(menu, owner, menu.backpackSlots(), 0, ClickType.QUICK_MOVE);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).getCount() == 1
				&& pumpkins(CreatureBackpacks.items(wolf)) == 2 && pumpkins(owner.getInventory()) == 0,
				"WORN: a shift-click does not put one on and the rest into the backpack: it wears "
						+ wolf.getItemBySlot(EquipmentSlot.HEAD));

		click(menu, owner, worn, 0, ClickType.PICKUP);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && menu.getCarried().getCount() == 1,
				"WORN: a click does not take it off");
		click(menu, owner, worn, 0, ClickType.PICKUP);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).getCount() == 1 && menu.getCarried().isEmpty(),
				"WORN: a click does not put it on again");

		// two alike change places: they stay two stacks, or using one up would take the other with it
		owner.getInventory().setItem(HOTBAR, new ItemStack(Items.CARVED_PUMPKIN));
		click(menu, owner, worn, HOTBAR, ClickType.SWAP);
		ItemStack head = wolf.getItemBySlot(EquipmentSlot.HEAD);
		ItemStack held = owner.getInventory().getItem(HOTBAR);
		helper.assertTrue(head != held && head.getCount() == 1 && held.getCount() == 1,
				"WORN: the creature and its owner share one stack after a swap");

		click(menu, owner, worn, 0, ClickType.QUICK_MOVE);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && pumpkins(owner.getInventory()) == 2
				&& pumpkins(CreatureBackpacks.items(wolf)) == 2,
				"WORN: a shift-click does not bring it back to its owner");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aWornSlotRefusesWhatItsAddonRefuses(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 392);
		CreatureScene.TestPlayer owner = scene.player("WornRefused", scene.at(0, 0));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, false);
		wolf.addTag(CreatureScene.WORN_TAG);
		FollowerMenu menu = open(helper, owner, wolf);
		int worn = menu.wornSlots().getFirst().index;
		menu.setCarried(new ItemStack(Items.DIRT));
		click(menu, owner, worn, 0, ClickType.PICKUP);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && menu.getCarried().is(Items.DIRT),
				"WORN: the slot took an item that does not fit");
		menu.setCarried(ItemStack.EMPTY);

		wolf.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
		wolf.addTag(CreatureScene.WORN_LOCKED_TAG);
		click(menu, owner, worn, 0, ClickType.PICKUP);
		click(menu, owner, worn, 0, ClickType.QUICK_MOVE);
		click(menu, owner, worn, HOTBAR, ClickType.SWAP);
		click(menu, owner, worn, 0, ClickType.THROW);
		helper.assertTrue(wolf.getItemBySlot(EquipmentSlot.HEAD).getCount() == 1 && menu.getCarried().isEmpty()
				&& pumpkins(owner.getInventory()) == 0, "WORN: an item its add-on holds fast came off");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aWornSlotIsThereOnlyNearAndWhileTheCreatureHasIt(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 393);
		CreatureScene.TestPlayer owner = scene.player("WornFar", scene.at(0, 0));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, false);
		helper.assertTrue(open(helper, owner, wolf).wornSlots().isEmpty(), "WORN: a creature without the slot shows it");
		owner.closeContainer();
		wolf.addTag(CreatureScene.WORN_TAG);
		FollowerMenu near = open(helper, owner, wolf);
		helper.assertTrue(near.stillValid(owner), "WORN premise: the panel is not valid");
		wolf.removeTag(CreatureScene.WORN_TAG);
		helper.assertTrue(!near.stillValid(owner), "WORN: the panel stays open on a slot the creature lost");
		wolf.addTag(CreatureScene.WORN_TAG);
		Vec3 far = scene.at(-11, 0);
		owner.setPos(far.x, far.y, far.z);
		helper.assertTrue(!near.stillValid(owner), "WORN: the panel's slots reach a creature far away");
		owner.closeContainer();
		helper.assertTrue(open(helper, owner, wolf).wornSlots().isEmpty(), "WORN: a panel opened from afar shows the slot");
		owner.closeContainer();
		helper.succeed();
	}
}
