package rotp.addons.madeinheaven.state;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Loaded only when Curios is present. */
final class CuriosInventoryReset {
    private CuriosInventoryReset() {}

    static void clear(ServerPlayer player) {
        CuriosApi.getCuriosInventory(player).ifPresent(inventory -> {
            for (var curio : inventory.getCurios().values()) {
                clearStacks(curio.getStacks());
                clearStacks(curio.getCosmeticStacks());
            }
        });
    }

    private static void clearStacks(IDynamicStackHandler handler) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (!handler.getStackInSlot(slot).is(MadeInHeavenAddon.STAND_PROOF)) {
                handler.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
    }
}
