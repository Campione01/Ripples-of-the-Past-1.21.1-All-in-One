package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import rotp.addons.milagroman.Spending;

/** Whether a trader takes cursed money. If not, no goods lie ready, and the trader refuses in their own way. */
@Mixin(MerchantContainer.class)
abstract class MerchantContainerMixin {
    @Shadow @Final private Merchant merchant;
    @Shadow private int futureXp;

    @Shadow
    public abstract ItemStack getItem(int index);

    @ModifyExpressionValue(method = "updateSellItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/trading/MerchantOffer;assemble()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack milagroman$goods(ItemStack goods) {
        return Spending.goodsFor(merchant, getItem(0), getItem(1), goods);
    }

    @Inject(method = "updateSellItem", at = @At("TAIL"))
    private void milagroman$noExperienceWithoutGoods(CallbackInfo ci) {
        if (getItem(2).isEmpty()) futureXp = 0;
    }
}
