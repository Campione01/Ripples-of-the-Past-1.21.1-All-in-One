package rotp.addons.sbrextras.mixin.plate;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.plate.PlateAnvil;

@Mixin(AnvilMenu.class)
abstract class PlateAnvilMixin {
    @Shadow private String itemName;

    @Inject(method = "mayPickup", at = @At("RETURN"), cancellable = true)
    private void extras$recheckPlate(Player player, boolean hasStack, CallbackInfoReturnable<Boolean> result) {
        AnvilMenu menu = (AnvilMenu) (Object) this;
        if (result.getReturnValue() && hasStack && !menu.getSlot(1).hasItem()
                && !PlateAnvil.check(player, menu.getSlot(0).getItem(), itemName, false)) {
            menu.createResult();
            result.setReturnValue(false);
        }
    }

    // Shift-click may already have emptied the result stack. The input and name are still intact.
    @Inject(method = "onTake", at = @At("HEAD"))
    private void extras$commitPlate(Player player, ItemStack output, CallbackInfo ci) {
        AnvilMenu menu = (AnvilMenu) (Object) this;
        if (!menu.getSlot(1).hasItem()) {
            PlateAnvil.check(player, menu.getSlot(0).getItem(), itemName, true);
        }
    }
}
