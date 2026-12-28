package rotp.addons.twoh.overwrite.mixin;

import java.util.List;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.MobBucketItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.ArenaHold;

@Mixin(ItemUtils.class)
abstract class ArenaBucketMixin {
    /** For the bucket or bottle that he has filled, emptied or drunk he gets another one. */
    @Inject(method = "createFilledResult(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;"
            + "Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"))
    private static void rotpTwoh$exchange(ItemStack used, Player player, ItemStack instead, boolean onlyOnce,
            CallbackInfoReturnable<ItemStack> info) {
        // The creature in it is not made of the bucket and would go with it.
        if (!(instead.getItem() instanceof MobBucketItem)) ArenaHold.madeOf(instead, List.of(used));
    }
}
