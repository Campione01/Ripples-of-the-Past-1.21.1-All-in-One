package rotp.addons.milagroman;

import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;

/**
 * What a player has in hand: their 41 slots, what hangs on the cursor, and what lies in a slot that is only a step of what they
 * are doing (crafting grid, payment, smithing) and comes back to them when they close it. A chest is not theirs.
 */
final class Hands {
    private static final int PAYMENT_SLOTS = 2;

    private Hands() {}

    /** One place in hand. The stack in it can be changed; {@link #clear} takes it away. */
    interface Held {
        ItemStack stack();

        void clear();
    }

    private record InContainer(Container container, int index) implements Held {
        @Override
        public ItemStack stack() {
            return container.getItem(index);
        }

        @Override
        public void clear() {
            container.setItem(index, ItemStack.EMPTY);
        }
    }

    private record OnCursor(AbstractContainerMenu menu) implements Held {
        @Override
        public ItemStack stack() {
            return menu.getCarried();
        }

        @Override
        public void clear() {
            menu.setCarried(ItemStack.EMPTY);
        }
    }

    /** Every cursed stack in the player's hands. */
    static void eachMoney(ServerPlayer player, Consumer<Held> action) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (Money.isCursed(inventory.getItem(i))) action.accept(new InContainer(inventory, i));
        }
        var menu = player.containerMenu;
        eachStep(player.inventoryMenu, action);
        if (menu != player.inventoryMenu) {
            eachStep(menu, action);
        }
        if (Money.isCursed(menu.getCarried())) action.accept(new OnCursor(menu));
    }

    private static void eachStep(AbstractContainerMenu menu, Consumer<Held> action) {
        for (Slot slot : menu.slots) {
            if (isStep(menu, slot) && Money.isCursed(slot.getItem())) {
                action.accept(new InContainer(slot.container, slot.getContainerSlot()));
            }
        }
    }

    static boolean isStep(AbstractContainerMenu menu, Slot slot) {
        // Only the grid that is emptied when it is closed. A Crafter's keeps its things, like a chest.
        return slot.container instanceof TransientCraftingContainer
                || slot.container instanceof MerchantContainer && slot.getContainerSlot() < PAYMENT_SLOTS
                || menu instanceof ItemCombinerMenu combiner && slot.index < combiner.getResultSlot()
                || menu instanceof BeaconMenu && slot.index == 0;
    }

    /** Takes all cursed money of this kind away, in hand and in the ender chest, and says which kind lay first. */
    static ItemStack strip(ServerPlayer player, Predicate<MoneyMark> which) {
        ItemStack[] first = {ItemStack.EMPTY};
        eachMoney(player, held -> {
            if (which.test(Money.mark(held.stack()))) {
                if (first[0].isEmpty()) first[0] = held.stack().copy();
                held.clear();
            }
        });
        var enderChest = player.getEnderChestInventory();
        for (int i = 0; i < enderChest.getContainerSize(); i++) {
            var mark = Money.mark(enderChest.getItem(i));
            if (mark != null && which.test(mark)) enderChest.setItem(i, ItemStack.EMPTY);
        }
        return first[0];
    }
}
