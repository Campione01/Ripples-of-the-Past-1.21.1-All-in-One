package rotp.addons.scarymonsters.gametest;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.tool.DinosaurTools;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryToolMenuInputGameTests {
    private static final String BATCH = "scary_tool_menu_input";
    private static final int TIMEOUT = 110 + GameTestChunkTickets.WAIT_TICKS;
    private static final int FIRST_INPUT = 0;
    private static final int SECOND_INPUT = 1;
    private static final int RESULT = 2;
    private static final int MAIN_INVENTORY_START = 9;
    private static final int MENU_INVENTORY_START = 3;
    private static final int LAST_HOTBAR_SLOT = 8;

    private ScaryToolMenuInputGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = TIMEOUT)
    public static void anvilPacketsRenameAndPreserveADinosaurizedTool(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "MenuAnvil", f -> {
            var player = f.owner;
            var inventory = player.getInventory();
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Rex"));
            ScaryToolGameTests.apply(f, sword);
            var mark = DinosaurTools.get(sword);
            var sharpness = f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SHARPNESS);
            inventory.setItem(MAIN_INVENTORY_START, sword);
            inventory.setItem(MAIN_INVENTORY_START + 1,
                    EnchantedBookItem.createForEnchantment(new EnchantmentInstance(sharpness, 1)));
            player.giveExperienceLevels(5);
            int startingLevels = player.experienceLevel;

            try {
                var menu = openMenu(f, player, Blocks.ANVIL, AnvilMenu.class);
                quickMove(player, MENU_INVENTORY_START);
                helper.assertTrue(inventory.getItem(MAIN_INVENTORY_START).isEmpty()
                                && mark.equals(DinosaurTools.get(menu.getSlot(FIRST_INPUT).getItem())),
                        "Shift-click did not move the dinosaurized sword into the anvil");

                player.connection.handleRenameItem(new ServerboundRenameItemPacket("Rex"));
                helper.assertTrue(menu.getSlot(RESULT).getItem().isEmpty() && menu.getCost() == 0,
                        "The unchanged plain name offered an anvil result or a charge");

                player.connection.handleRenameItem(new ServerboundRenameItemPacket("Tooth"));
                helper.assertTrue(menu.getSlot(RESULT).hasItem() && menu.getCost() == 1,
                        "The new name did not offer a one-level rename");

                quickMove(player, MENU_INVENTORY_START + 1);
                helper.assertTrue(menu.getSlot(SECOND_INPUT).getItem().is(Items.ENCHANTED_BOOK)
                                && menu.getSlot(RESULT).getItem().isEmpty() && menu.getCost() == 0,
                        "An enchanted book offered an output with a dinosaurized sword in the anvil");
                quickMove(player, SECOND_INPUT);
                helper.assertTrue(inventory.countItem(Items.ENCHANTED_BOOK) == 1 && menu.getCost() == 1,
                        "Returning the book did not restore the available rename");

                quickMove(player, RESULT);
                var renamed = inventory.getItem(LAST_HOTBAR_SLOT);
                helper.assertTrue(renamed.is(Items.DIAMOND_SWORD)
                                && Component.literal("Tooth").equals(renamed.get(DataComponents.CUSTOM_NAME))
                                && mark.equals(DinosaurTools.get(renamed)) && !renamed.isEnchanted()
                                && inventory.countItem(Items.DIAMOND_SWORD) == 1 && DinosaurTools.used(player) == 1,
                        "Taking the rename did not return the same marked sword with the new name");
                helper.assertTrue(!menu.getSlot(FIRST_INPUT).hasItem() && !menu.getSlot(RESULT).hasItem()
                                && player.experienceLevel == startingLevels - 1,
                        "Taking the rename did not consume the input and charge exactly one level");
            } finally {
                player.closeContainer();
                inventory.clearContent();
                DinosaurToolData.get(f.level).remove(mark.id());
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = TIMEOUT)
    public static void grindstonePacketsRestoreABorrowedDinosaurizedTool(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "MenuGrind", f -> {
            var borrower = f.player("MenuBorrower", f.at(0, 0, 2));
            var inventory = borrower.getInventory();
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Molar"));
            var restored = sword.copy();
            restored.setDamageValue(65);
            ScaryToolGameTests.apply(f, sword);
            // Restoring 80 damage at the boosted maximum of 312 rounds up to 65 at 250.
            sword.setDamageValue(80);
            var mark = DinosaurTools.get(sword);
            var data = DinosaurToolData.get(f.level);
            var enchanted = new ItemStack(Items.IRON_SWORD);
            enchanted.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SHARPNESS), 1);
            inventory.setItem(MAIN_INVENTORY_START, sword);
            inventory.setItem(MAIN_INVENTORY_START + 1, enchanted);

            try {
                var menu = openMenu(f, borrower, Blocks.GRINDSTONE, GrindstoneMenu.class);
                quickMove(borrower, MENU_INVENTORY_START);
                var remaining = inventory.getItem(MAIN_INVENTORY_START);
                var input = menu.getSlot(FIRST_INPUT).getItem();
                helper.assertTrue(remaining.isEmpty() && mark.equals(DinosaurTools.get(input)),
                        "Shift-click did not move the marked sword into the grindstone. Inventory held " + remaining
                                + " and the input held " + input + " with mark " + DinosaurTools.get(input));
                assertRestoredSword(helper, restored, menu.getSlot(RESULT).getItem(), "Previewing the output");
                int usedBefore = DinosaurTools.used(f.owner);
                var entryBefore = data.get(mark.id());
                helper.assertTrue(usedBefore == 1 && entryBefore != null && f.owner.getUUID().equals(entryBefore.owner()),
                        "Preview changed the original owner's dinosaurized tool entry. Used " + usedBefore
                                + " with entry " + entryBefore);

                quickMove(borrower, MENU_INVENTORY_START + 1);
                helper.assertTrue(menu.getSlot(SECOND_INPUT).getItem().isEnchanted() && !menu.getSlot(RESULT).hasItem(),
                        "The grindstone offered to combine a dinosaurized sword with a second sword");
                quickMove(borrower, SECOND_INPUT);
                quickMove(borrower, RESULT);
                assertRestoredSword(helper, restored, inventory.getItem(LAST_HOTBAR_SLOT), "Taking the output");
                helper.assertTrue(!menu.getSlot(FIRST_INPUT).hasItem() && !menu.getSlot(SECOND_INPUT).hasItem()
                                && !menu.getSlot(RESULT).hasItem(),
                        "Taking the grindstone output did not consume its input");
                int usedAfter = DinosaurTools.used(f.owner);
                var entryAfter = data.get(mark.id());
                helper.assertTrue(usedAfter == 0 && entryAfter == null,
                        "Taking the grindstone output did not release the original owner's dinosaurized tool entry. Used "
                                + usedAfter + " with entry " + entryAfter);

                quickMove(borrower, MENU_INVENTORY_START);
                helper.assertTrue(menu.getSlot(FIRST_INPUT).getItem().isEnchanted(),
                        "The unmarked enchanted sword did not return to the grindstone");
                quickMove(borrower, RESULT);
                var disenchanted = inventory.getItem(LAST_HOTBAR_SLOT - 1);
                helper.assertTrue(disenchanted.is(Items.IRON_SWORD) && !disenchanted.isEnchanted()
                                && !DinosaurTools.isDinosaurized(disenchanted) && inventory.countItem(Items.IRON_SWORD) == 2,
                        "The ordinary grindstone operation did not return a disenchanted sword");
            } finally {
                borrower.closeContainer();
                inventory.clearContent();
                data.remove(mark.id());
            }
            helper.succeed();
        });
    }

    private static void assertRestoredSword(GameTestHelper helper, ItemStack expected, ItemStack actual, String action) {
        helper.assertTrue(ItemStack.matches(expected, actual),
                action + " returned " + actual + " with name " + actual.get(DataComponents.CUSTOM_NAME)
                        + ", damage " + actual.getDamageValue() + "/" + actual.getMaxDamage()
                        + " and dinosaurized mark " + DinosaurTools.get(actual));
    }

    private static <M extends AbstractContainerMenu> M openMenu(Fixture f, ServerPlayer player, Block block,
            Class<M> type) {
        var pos = BlockPos.containing(player.position().add(2.0, 0.0, 0.0));
        f.level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        f.level.setBlockAndUpdate(pos, block.defaultBlockState());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(-0.5, 0.0, 0.0), Direction.WEST, pos, false);
        var used = player.gameMode.useItemOn(player, f.level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        f.helper.assertTrue(used.consumesAction() && type.isInstance(player.containerMenu)
                        && player.containerMenu.stillValid(player),
                "Using " + block + " did not open its valid server menu");
        return type.cast(player.containerMenu);
    }

    private static void quickMove(ServerPlayer player, int slot) {
        var menu = player.containerMenu;
        player.connection.handleContainerClick(new ServerboundContainerClickPacket(
                menu.containerId, menu.getStateId(), slot, 0, ClickType.QUICK_MOVE, ItemStack.EMPTY,
                new Int2ObjectOpenHashMap<>()));
    }
}
