package rotp.addons.sugarmountain.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(MerchantContainer.class)
abstract class MerchantContainerMixin {
    @Shadow @Final private Merchant merchant;

    @Shadow public abstract ItemStack getItem(int index);

    // Quick-move merges this copy into the inventory before MerchantResultSlot.onTake.
    @ModifyExpressionValue(method = "updateSellItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/trading/MerchantOffer;assemble()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack sugarMountain$stampPreview(ItemStack result) {
        int payer = SunsetLedger.tradePayer(merchant.getTradingPlayer(), getItem(0), getItem(1));
        if (payer >= 0) {
            SunsetLedger.markPurchase(getItem(payer), result);
        }
        return result;
    }
}
