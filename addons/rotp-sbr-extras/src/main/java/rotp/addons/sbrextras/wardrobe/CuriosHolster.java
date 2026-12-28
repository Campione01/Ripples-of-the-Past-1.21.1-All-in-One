package rotp.addons.sbrextras.wardrobe;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

/** Loaded only when both Spin and Curios are present. */
final class CuriosHolster {
    private CuriosHolster() {}

    static ItemStack find(Player player, Item holster) {
        var inventory = CuriosApi.getCuriosInventory(player).orElse(null);
        if (inventory == null) return ItemStack.EMPTY;
        var equipped = inventory.findFirstCurio(holster);
        if (equipped.isPresent()) return equipped.get().stack();
        // A cosmetic belt is drawn by CuriosLayer too. Never draw a second belt over it.
        for (var slots : inventory.getCurios().values()) {
            var cosmetics = slots.getCosmeticStacks();
            for (int i = 0; i < cosmetics.getSlots(); i++) {
                ItemStack stack = cosmetics.getStackInSlot(i);
                if (stack.is(holster)) return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
