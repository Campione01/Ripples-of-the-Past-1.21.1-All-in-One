package rotp.addons.bdth.menu;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.data.GhostPocket;

/**
 * The ghost pocket's 27-slot chest menu. Its pocket slots admit only ghost items on every route (direct click, number
 * key swap, quick move), which a plain chest slot does not ask its container about.
 */
public class GhostPocketMenu extends ChestMenu {
    public static final int ROWS = 3;

    public GhostPocketMenu(int containerId, Inventory playerInventory, Container pocket) {
        super(BdthAddon.POCKET_MENU.get(), containerId, playerInventory, pocket, ROWS);
        for (int i = 0; i < ROWS * 9; ++i) {
            Slot plain = slots.get(i);
            Slot ghost = new GhostSlot(pocket, plain.getContainerSlot(), plain.x, plain.y);
            ghost.index = i;
            slots.set(i, ghost);
        }
    }

    public static ChestMenu client(int containerId, Inventory playerInventory) {
        return new GhostPocketMenu(containerId, playerInventory, new GhostPocket());
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && super.stillValid(player);
    }

    static final class GhostSlot extends Slot {
        GhostSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return GhostPocket.accepts(stack);
        }
    }
}
