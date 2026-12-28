package rotp.addons.sugarmountain.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(MerchantResultSlot.class)
abstract class MerchantResultSlotMixin {
    @Shadow @Final private MerchantContainer slots;
    @Unique private ItemStack sugarMountain$quickPurchase = ItemStack.EMPTY;

    // Quick-move passes only the remainder to onTake, even if the whole stack fit.
    @Inject(method = "onQuickCraft(Lnet/minecraft/world/item/ItemStack;I)V", at = @At("HEAD"))
    private void sugarMountain$rememberDelivery(ItemStack stack, int amount, CallbackInfo ci) {
        sugarMountain$quickPurchase = SunsetLedger.stamped(stack) ? stack.copyWithCount(amount) : ItemStack.EMPTY;
    }

    @Inject(method = "onTake", at = @At("RETURN"))
    private void sugarMountain$clearDelivery(Player player, ItemStack stack, CallbackInfo ci) {
        sugarMountain$quickPurchase = ItemStack.EMPTY;
    }

    // Vanilla retries with reversed arguments. Keep the same physical slot order as the preview.
    @WrapOperation(method = "onTake", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/trading/MerchantOffer;take"
                    + "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z"), require = 2)
    private boolean sugarMountain$settleTrade(MerchantOffer offer, ItemStack a, ItemStack b,
            Operation<Boolean> next, @Local(argsOnly = true) Player player, @Local(argsOnly = true) ItemStack stack) {
        if (!(player instanceof ServerPlayer buyer)) {
            return next.call(offer, a, b);
        }
        ItemStack first = slots.getItem(0);
        ItemStack second = slots.getItem(1);
        ItemStack beforeFirst = SunsetLedger.stamped(first) ? first.copy() : ItemStack.EMPTY;
        ItemStack beforeSecond = SunsetLedger.stamped(second) ? second.copy() : ItemStack.EMPTY;
        // The same choice stamped the preview, so the goods join the trial they name.
        int payer = SunsetLedger.tradePayer(buyer, first, second);
        if (!next.call(offer, a, b)) {
            return false;
        }
        ItemStack received = sugarMountain$quickPurchase.isEmpty() ? stack : sugarMountain$quickPurchase;
        int paidFirst = beforeFirst.getCount() - first.getCount();
        int paidSecond = beforeSecond.getCount() - second.getCount();
        if (paidFirst > 0) {
            SunsetLedger.purchase(buyer, beforeFirst, paidFirst, payer == 0 ? received : ItemStack.EMPTY);
        }
        if (paidSecond > 0) {
            SunsetLedger.purchase(buyer, beforeSecond, paidSecond, payer == 1 ? received : ItemStack.EMPTY);
        }
        return true;
    }
}
