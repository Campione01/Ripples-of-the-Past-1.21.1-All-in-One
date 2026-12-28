package rotp.addons.scarymonsters.gametest;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The coffee in survival: both recipes, the recipe book and the drink. */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCoffeeGameTests {
    private static final String BATCH = "scary_coffee";
    private static final int TIMEOUT = 40 + GameTestChunkTickets.WAIT_TICKS;
    // The crafting table's menu: the result, then the grid from 1, then the inventory, hotbar last.
    private static final int RESULT = 0;
    private static final int[] CUP_SHAPE = {1, 3, 4, 5, 6};

    private ScaryCoffeeGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = TIMEOUT)
    public static void aSurvivalPlayerCraftsTheCupAndTheCoffeeAndDrinksIt(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "Coffee", f -> {
            var player = f.owner;
            var inventory = player.getInventory();
            Item cup = ScaryMonstersAddon.COFFEE_EMPTY.get();
            Item coffee = ScaryMonstersAddon.COFFEE_FULL.get();
            try {
                inventory.clearContent();
                var cupRecipe = recipe(f, "coffee_empty");
                var coffeeRecipe = recipe(f, "coffee_full");
                helper.assertTrue(!player.getRecipeBook().contains(cupRecipe)
                                && !player.getRecipeBook().contains(coffeeRecipe),
                        "A new player's recipe book already had the coffee recipes");

                inventory.setItem(9, new ItemStack(Items.IRON_NUGGET, CUP_SHAPE.length));
                player.containerMenu.broadcastChanges();
                helper.assertTrue(player.getRecipeBook().contains(cupRecipe),
                        "Holding iron nuggets did not put the cup's recipe in the recipe book");

                var table = ScaryToolMenuInputGameTests.openMenu(f, player, Blocks.CRAFTING_TABLE,
                        CraftingMenu.class);
                click(player, menuSlot(inventory, Items.IRON_NUGGET), 0);
                for (int slot : CUP_SHAPE) click(player, slot, 1);
                helper.assertTrue(table.getSlot(RESULT).getItem().is(cup)
                                && table.getSlot(RESULT).getItem().getCount() == 1,
                        "Five iron nuggets did not offer one empty cup: " + table.getSlot(RESULT).getItem());
                ScaryToolMenuInputGameTests.quickMove(player, RESULT);
                player.containerMenu.broadcastChanges();
                helper.assertTrue(inventory.countItem(cup) == 1 && inventory.countItem(Items.IRON_NUGGET) == 0,
                        "Taking the cup did not use up the five nuggets for one cup");
                helper.assertTrue(player.getRecipeBook().contains(coffeeRecipe),
                        "Holding the cup did not put the coffee's recipe in the recipe book");

                inventory.setItem(9, new ItemStack(Items.COCOA_BEANS));
                player.containerMenu.broadcastChanges();
                click(player, menuSlot(inventory, cup), 0);
                click(player, 1, 0);
                click(player, menuSlot(inventory, Items.COCOA_BEANS), 0);
                click(player, 2, 0);
                helper.assertTrue(table.getSlot(RESULT).getItem().is(coffee),
                        "The cup and cocoa beans did not offer the coffee: " + table.getSlot(RESULT).getItem());
                ScaryToolMenuInputGameTests.quickMove(player, RESULT);
                helper.assertTrue(inventory.countItem(coffee) == 1 && inventory.countItem(cup) == 0
                        && inventory.countItem(Items.COCOA_BEANS) == 0, "Taking the coffee did not use up both");
                player.closeContainer();

                var drink = inventory.removeItemNoUpdate(inventory.findSlotMatchingItem(new ItemStack(coffee)));
                player.setItemInHand(InteractionHand.OFF_HAND, drink);
                f.power.setStamina(0.0F);
                player.gameMode.useItem(player, f.level, drink, InteractionHand.OFF_HAND);
                helper.assertTrue(player.isUsingItem() && player.getUseItem() == drink,
                        "Using the coffee did not start drinking it");
                player.eatForTest(drink);
                helper.assertTrue(player.getOffhandItem().is(cup) && player.getOffhandItem().getCount() == 1
                                && inventory.countItem(coffee) == 0,
                        "Drinking the coffee did not leave its cup in the hand: " + player.getOffhandItem());
                helper.assertTrue(f.power.getStamina() == f.power.getMaxStamina(),
                        "Drinking the coffee did not fill the Stand's stamina: " + f.power.getStamina());
            } finally {
                player.closeContainer();
                inventory.clearContent();
            }
            helper.succeed();
        });
    }

    private static RecipeHolder<?> recipe(Fixture f, String path) {
        var recipe = f.level.getRecipeManager().byKey(ScaryMonstersAddon.id(path)).orElse(null);
        f.helper.assertTrue(recipe != null, "No recipe " + ScaryMonstersAddon.id(path) + " is loaded");
        return recipe;
    }

    private static int menuSlot(Inventory inventory, Item item) {
        int slot = inventory.findSlotMatchingItem(new ItemStack(item));
        return slot < 9 ? 37 + slot : slot + 1;
    }

    private static void click(ServerPlayer player, int slot, int button) {
        var menu = player.containerMenu;
        player.connection.handleContainerClick(new ServerboundContainerClickPacket(
                menu.containerId, menu.getStateId(), slot, button, ClickType.PICKUP, ItemStack.EMPTY,
                new Int2ObjectOpenHashMap<>()));
    }
}
