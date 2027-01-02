package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import rotp.addons.milagroman.Spending;

/** What was paid in a trade, and whether the emeralds came from the cursed villager. */
@Mixin(MerchantResultSlot.class)
abstract class MerchantResultSlotMixin {
    @Shadow @Final private MerchantContainer slots;
    @Shadow @Final private Merchant merchant;

    @WrapMethod(method = "onTake")
    private void milagroman$traded(Player player, ItemStack goods, Operation<Void> original) {
        if (!(player instanceof ServerPlayer buyer)) {
            original.call(player, goods);
            return;
        }
        var offer = slots.getActiveOffer();
        boolean nobodys = offer != null && Spending.isNobodysMoney(buyer, merchant, offer.getResult());
        ItemStack laidFirst = slots.getItem(0).copy();
        int[] before = Spending.countPayment(slots.getItem(0), slots.getItem(1));
        original.call(player, goods);
        if (Spending.traded(buyer, merchant, goods, nobodys, laidFirst, before, Spending.countPayment(slots.getItem(0), slots.getItem(1)))) {
            // The next goods were laid out before this trade was written down.
            slots.updateSellItem();
        }
    }
}
