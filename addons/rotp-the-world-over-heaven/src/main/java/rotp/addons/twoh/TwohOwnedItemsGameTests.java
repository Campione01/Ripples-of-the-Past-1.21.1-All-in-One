package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOwnedItemsGameTests {
    @GameTest(template = "empty")
    public static void a45HiddenLecternRecordsOrdinaryInventoryOnClose(GameTestHelper helper) {
        TwohMockPlayer player = login(helper);
        openLectern(helper, player);
        player.getInventory().setItem(0, new ItemStack(Items.BREAD));
        player.containerMenu.broadcastChanges();
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.BREAD), "Lectern unexpectedly exposed the player slot");

        player.closeContainer();
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "Vanilla did not close the lectern");
        helper.assertTrue(TwohOwnedItems.contains(player, Items.BREAD), "Closing the lectern did not record ordinary inventory");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a45HiddenLecternRecordsOrdinaryInventoryEveryHundredTicks(GameTestHelper helper) {
        TwohMockPlayer player = login(helper);
        openLectern(helper, player);
        player.getInventory().setItem(0, new ItemStack(Items.BREAD));
        postPlayerTicks(player, 99);
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.BREAD), "Lectern inventory scan ran before tick 100");
        postPlayerTicks(player, 1);
        helper.assertTrue(player.containerMenu instanceof LecternMenu, "Lectern closed during the tick test");
        helper.assertTrue(TwohOwnedItems.contains(player, Items.BREAD), "Open lectern did not record ordinary inventory at tick 100");

        player.getInventory().setItem(0, new ItemStack(Items.APPLE));
        postPlayerTicks(player, 99);
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.APPLE), "Second lectern inventory scan ran before tick 200");
        postPlayerTicks(player, 1);
        helper.assertTrue(TwohOwnedItems.contains(player, Items.APPLE), "Open lectern did not record ordinary inventory at tick 200");

        postPlayerTicks(player, 40);
        openLectern(helper, player);
        player.getInventory().setItem(0, new ItemStack(Items.COOKIE));
        postPlayerTicks(player, 99);
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.COOKIE), "A new lectern reused the previous menu's timer");
        postPlayerTicks(player, 1);
        helper.assertTrue(TwohOwnedItems.contains(player, Items.COOKIE), "New lectern did not record ordinary inventory at tick 100");
        player.closeContainer();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a45VisibleChestTracksPlayerSlotsWithoutFallbackScans(GameTestHelper helper) {
        TwohMockPlayer player = login(helper);
        SimpleContainer chest = new SimpleContainer(27);
        helper.assertTrue(player.openMenu(new SimpleMenuProvider(
                (id, inventory, owner) -> ChestMenu.threeRows(id, inventory, chest), Component.literal("Ownership chest")))
                .isPresent(), "Vanilla did not open the chest");
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        player.getInventory().setItem(0, new ItemStack(Items.BREAD));
        player.containerMenu.broadcastChanges();
        helper.assertTrue(TwohOwnedItems.contains(player, Items.BREAD), "Visible player slot was not tracked");
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.DIAMOND), "External chest slot counted as owned");

        // There is no slot broadcast between this insertion and closing the menu in this fixture.
        player.getInventory().setItem(1, new ItemStack(Items.APPLE));
        postPlayerTicks(player, 100);
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.APPLE), "Visible menu used the hidden-menu tick scan");
        player.closeContainer();
        helper.assertTrue(!TwohOwnedItems.contains(player, Items.APPLE), "Visible menu used the hidden-menu close scan");
        player.inventoryMenu.broadcastChanges();
        helper.assertTrue(TwohOwnedItems.contains(player, Items.APPLE), "Inventory listener did not resume observing player slots");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b36OwnedCommandsCheckPermissionAndModifyTheRecord(GameTestHelper helper)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = login(helper);
        var server = helper.getLevel().getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var source = server.createCommandSourceStack().withEntity(player).withPermission(2).withSuppressedOutput();
        String add = "twoh owned add @s minecraft:stick";
        helper.assertTrue(dispatcher.parse(add, source.withPermission(0)).getContext().getCommand() == null,
                "The owned-item command accepted an unprivileged sender");
        helper.assertTrue(dispatcher.execute(add, source) == 1 && TwohOwnedItems.contains(player, Items.STICK),
                "Owned add did not add the item ID");
        helper.assertValueEqual(dispatcher.execute(add, source), 0, "Owned add must report idempotent writes");
        helper.assertValueEqual(dispatcher.execute("twoh owned list @s", source), 1, "Owned list size");
        helper.assertTrue(dispatcher.execute("twoh owned remove @s minecraft:stick", source) == 1
                        && !TwohOwnedItems.contains(player, Items.STICK), "Owned remove did not clear the item ID");
        dispatcher.execute(add, source);
        dispatcher.execute("twoh owned add @s minecraft:paper", source);
        helper.assertTrue(dispatcher.execute("twoh owned clear @s", source) == 2
                        && TwohOwnedItems.ownedIds(player).isEmpty(), "Owned clear did not empty the record");
        helper.succeed();
    }

    private static TwohMockPlayer login(GameTestHelper helper) {
        TwohMockPlayer player = new TwohMockPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.initInventoryMenu();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(player));
        return player;
    }

    private static void openLectern(GameTestHelper helper, TwohMockPlayer player) {
        helper.assertTrue(player.openMenu(new SimpleMenuProvider(
                (id, inventory, owner) -> new LecternMenu(id), Component.literal("Ownership lectern"))).isPresent(),
                "Vanilla did not open the lectern");
        helper.assertTrue(player.containerMenu instanceof LecternMenu
                && player.containerMenu.slots.stream().noneMatch(slot -> slot.container == player.getInventory()),
                "Lectern fixture must hide all player slots");
    }

    private static void postPlayerTicks(TwohMockPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        }
    }
}
