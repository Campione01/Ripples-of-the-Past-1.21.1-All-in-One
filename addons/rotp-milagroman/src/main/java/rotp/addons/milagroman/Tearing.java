package rotp.addons.milagroman;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import rotp.addons.milagroman.mixin.ResultSlotAccessor;

/**
 * Using cursed money for anything but a trade tears it. In a crafting grid, at the smithing table and in a beacon one sees what
 * would come of it; whoever takes that gets their other ingredients back, and the money multiplies.
 */
public final class Tearing {
    private Tearing() {}

    /**
     * Something is about to be taken out of this slot: into an empty hand, onto the same in hand, into a bundle, thrown. If it
     * was made with cursed money it is not handed over, on neither side, and on the server the money is torn.
     */
    public static boolean onTake(Slot result, Player player) {
        AbstractContainerMenu menu = player.containerMenu;
        Container inputs = inputsOf(menu, result);
        if (inputs == null || !result.hasItem() || !hasMoney(inputs)) return false;
        if (player instanceof ServerPlayer server && Curse.isReal(server)) tear(server, menu, inputs);
        return true;
    }

    /** The two clicks that move a result without taking it out of its slot first: with shift, and with the key of a place in the bar. */
    public static boolean onClick(AbstractContainerMenu menu, int slotId, int button, ClickType type, Player player) {
        if (slotId < 0 || slotId >= menu.slots.size()) return false;
        // The number comes from the client.
        boolean inBar = Inventory.isHotbarSlot(button) || button == Inventory.SLOT_OFFHAND;
        boolean moves = type == ClickType.QUICK_MOVE || type == ClickType.SWAP && inBar && player.getInventory().getItem(button).isEmpty();
        return moves && onTake(menu.slots.get(slotId), player);
    }

    @Nullable
    private static Container inputsOf(AbstractContainerMenu menu, Slot result) {
        if (result instanceof ResultSlot) return ((ResultSlotAccessor) result).milagroman$craftSlots();
        if (menu instanceof SmithingMenu smithing && result == menu.slots.get(smithing.getResultSlot())) return menu.slots.getFirst().container;
        return null;
    }

    private static boolean hasMoney(Container inputs) {
        for (int i = 0; i < inputs.getContainerSize(); i++) {
            if (Money.isCursed(inputs.getItem(i))) return true;
        }
        return false;
    }

    private static void tear(ServerPlayer player, AbstractContainerMenu menu, Container inputs) {
        var money = new ArrayList<ItemStack>();
        var others = new ArrayList<ItemStack>();
        for (int i = 0; i < inputs.getContainerSize(); i++) {
            ItemStack stack = inputs.removeItemNoUpdate(i);
            if (!stack.isEmpty()) (Money.isCursed(stack) ? money : others).add(stack);
        }
        inputs.setChanged();
        menu.slotsChanged(inputs);
        // Before the money takes every free place.
        for (ItemStack other : others) giveBack(player, other);
        for (ItemStack torn : money) Curse.destroyed(player.server, torn, player);
    }

    /** Into the bag, and what finds no room there to their feet, where only they can take it. */
    static void giveBack(ServerPlayer player, ItemStack stack) {
        Inventory inventory = player.getInventory();
        // Place by place: Inventory.add without one throws away what a full creative inventory cannot hold.
        while (!stack.isEmpty()) {
            int place = inventory.getSlotWithRemainingSpace(stack);
            if (place == Inventory.NOT_FOUND_INDEX) place = inventory.getFreeSlot();
            if (place == Inventory.NOT_FOUND_INDEX) break;
            inventory.add(place, stack.split(stack.getMaxStackSize() - inventory.getItem(place).getCount()));
        }
        if (stack.isEmpty()) return;
        var lying = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack, 0, 0, 0);
        lying.setTarget(player.getUUID());
        lying.setDefaultPickUpDelay();
        player.level().addFreshEntity(lying);
    }

    /** Whether the payment in this beacon is cursed. Then the beacon does nothing, and the money is torn. */
    public static boolean onBeacon(BeaconMenu menu) {
        Slot payment = menu.slots.getFirst();
        if (!Money.isCursed(payment.getItem()) || !(menu.slots.getLast().container instanceof Inventory inventory)) return false;
        ItemStack torn = payment.remove(1);
        if (inventory.player instanceof ServerPlayer player && Curse.isReal(player)) Curse.destroyed(player.server, torn, player);
        return true;
    }

    /** What is in the grid, as if it were ordinary money: only a player's own grid is asked so. */
    public static CraftingInput asIfClean(Player player, CraftingInput input) {
        boolean cursed = false;
        for (ItemStack stack : input.items()) cursed |= Money.isCursed(stack);
        if (!cursed || !(player instanceof ServerPlayer server) || !Curse.isReal(server)) return input;
        List<ItemStack> clean = input.items().stream().map(Money::asIfClean).toList();
        return CraftingInput.of(input.width(), input.height(), clean);
    }

    public static ItemStack asIfClean(ItemStack stack) {
        return Money.isCursed(stack) ? Money.asIfClean(stack) : stack;
    }
}
