package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.d4c.D4CCorpseAssembly;

@Mixin({CraftingMenu.class, InventoryMenu.class})
public abstract class CorpseCraftingMenuMixin {
    @WrapMethod(method = "quickMoveStack")
    private ItemStack d4c$quickMoveCorpse(Player player, int slotIndex, Operation<ItemStack> next) {
        if (slotIndex != 0 || !(player instanceof ServerPlayer serverPlayer)) return next.call(player, slotIndex);
        var slot = ((AbstractContainerMenu) (Object) this).getSlot(slotIndex);
        ItemStack result = slot.getItem();
        if (!(slot instanceof D4CCorpseAssembly.ResultGrid grid) || !D4CCorpseAssembly.isAssembly(result)) {
            return next.call(player, slotIndex);
        }
        if (!slot.mayPickup(player)) return ItemStack.EMPTY;
        return D4CCorpseAssembly.quickMove(grid, result, serverPlayer, () -> next.call(player, slotIndex));
    }
}
