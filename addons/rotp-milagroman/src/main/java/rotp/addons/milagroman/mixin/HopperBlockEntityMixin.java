package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import rotp.addons.milagroman.Money;

/** No hopper touches cursed money. */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"),
            cancellable = true)
    private static void milagroman$leaveLying(Container container, ItemEntity item, CallbackInfoReturnable<Boolean> cir) {
        if (Money.isCursed(item.getItem())) cir.setReturnValue(false);
    }

    @ModifyReturnValue(method = {"canPlaceItemInContainer", "canTakeItemFromContainer"}, at = @At("RETURN"))
    private static boolean milagroman$leaveInPlace(boolean original, @Local(argsOnly = true) ItemStack stack) {
        return original && !Money.isCursed(stack);
    }
}
