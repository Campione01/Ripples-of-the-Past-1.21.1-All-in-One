package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** What goes into a player's own bag and out of it: all of it or nothing, in creative mode as well. Server thread. */
public final class Pockets {
    private Pockets() {}

    /** Whether all of these find room in his bag at once. Worn things and the other hand are left alone. */
    public static boolean fits(Inventory bag, List<ItemStack> stacks) {
        var cells = new ArrayList<ItemStack>(Inventory.INVENTORY_SIZE);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) cells.add(bag.getItem(slot).copy());
        for (var stack : stacks) {
            if (!lay(cells, stack)) return false;
        }
        return true;
    }

    /** Ask {@link #fits} first. */
    public static void give(Inventory bag, ItemStack stack) {
        var cells = new ArrayList<ItemStack>(Inventory.INVENTORY_SIZE);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) cells.add(bag.getItem(slot).copy());
        if (!lay(cells, stack)) throw new IllegalStateException("No room for " + stack);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (!ItemStack.matches(cells.get(slot), bag.getItem(slot))) bag.setItem(slot, cells.get(slot));
        }
        bag.setChanged();
    }

    private static boolean lay(List<ItemStack> cells, ItemStack stack) {
        int left = stack.getCount();
        for (var cell : cells) {
            if (left == 0) return true;
            if (!ItemStack.isSameItemSameComponents(cell, stack)) continue;
            int more = Math.clamp(cell.getMaxStackSize() - cell.getCount(), 0, left);
            cell.grow(more);
            left -= more;
        }
        for (int slot = 0; slot < cells.size() && left > 0; slot++) {
            if (!cells.get(slot).isEmpty()) continue;
            int more = Math.min(left, stack.getMaxStackSize());
            cells.set(slot, stack.copyWithCount(more));
            left -= more;
        }
        return left == 0;
    }

    /** How many of this very thing he has on him, in his bag and worn. */
    public static int count(ServerPlayer player, ItemStack like) {
        return Cells.of(player).cells().stream().map(Cell::stack).filter(stack -> ItemStack.isSameItemSameComponents(stack, like))
                .mapToInt(ItemStack::getCount).sum();
    }

    /** Takes that many of this very thing from him. Ask {@link #count} first. */
    public static void take(ServerPlayer player, ItemStack stack) {
        int left = stack.getCount();
        for (var cell : Cells.of(player).cells()) {
            var here = cell.stack();
            if (left == 0) return;
            if (!ItemStack.isSameItemSameComponents(here, stack)) continue;
            int some = Math.min(left, here.getCount());
            if (cell.write(here.copyWithCount(here.getCount() - some))) left -= some;
        }
    }
}
