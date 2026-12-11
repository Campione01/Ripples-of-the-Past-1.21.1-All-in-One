package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseAssembly;

@Mixin(AbstractContainerMenu.class)
public abstract class CorpseCraftingClickMixin {
    @Shadow private int quickcraftStatus;

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void d4c$takeCorpseResultByHotkey(int index, int button, ClickType action, Player player, CallbackInfo info) {
        if (!(player instanceof ServerPlayer serverPlayer) || index < 0 || quickcraftStatus != 0
                || action != ClickType.SWAP && action != ClickType.CLONE) return;
        var slot = ((AbstractContainerMenu) (Object) this).getSlot(index);
        ItemStack result = slot.getItem();
        if (!(slot instanceof D4CCorpseAssembly.ResultGrid grid) || !D4CCorpseAssembly.isAssembly(result)) return;
        if (action == ClickType.CLONE) {
            info.cancel();
        } else if ((button >= 0 && button < 9 || button == 40) && player.getInventory().getItem(button).isEmpty()
                && slot.mayPickup(player) && !D4CCorpseAssembly.take(grid, result, serverPlayer)) {
            slot.set(ItemStack.EMPTY);
            info.cancel();
        }
    }

    @WrapOperation(method = "doClick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/player/Player;drop"
                    + "(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity d4c$keepCanceledCraftingToss(Player player, ItemStack stack, boolean trace,
            Operation<ItemEntity> next, @Local(argsOnly = true, ordinal = 0) int slotIndex,
            @Local(argsOnly = true) ClickType action) {
        ItemEntity drop = next.call(player, stack, trace);
        if (action == ClickType.THROW && player instanceof ServerPlayer server && D4CCorpseAssembly.isAssembly(stack)) {
            var menu = (AbstractContainerMenu) (Object) this;
            if (menu.getSlot(slotIndex) instanceof D4CCorpseAssembly.ResultGrid
                    && (drop == null || server.serverLevel().getEntity(drop.getUUID()) != drop)) {
                // A vetoed toss must not consume the assembled output along with its ingredients.
                menu.setCarried(stack);
            }
        }
        return drop;
    }
}
