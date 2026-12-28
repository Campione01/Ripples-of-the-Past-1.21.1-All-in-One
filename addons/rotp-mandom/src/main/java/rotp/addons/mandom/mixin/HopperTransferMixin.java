package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.Direction;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(HopperBlockEntity.class)
abstract class HopperTransferMixin {
    // Only the successful branch of tryMoveInItem marks the destination changed.
    @Inject(method = "tryMoveInItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/Container;setChanged()V"))
    private static void rotpMandom$insert(Container source, Container destination, ItemStack stack,
            int slot, Direction direction, CallbackInfoReturnable<ItemStack> result) {
        if (source != null && !(source instanceof CompoundContainer)) {
            MandomTransfers.move(MandomTransfers.owner(source, 0), MandomTransfers.owner(destination, slot));
        }
    }

    // For a pull from a double chest only the caller still has the source index.
    @Inject(method = "tryTakeInItemFromSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/Container;setChanged()V"))
    private static void rotpMandom$pull(Hopper hopper, Container source, int slot, Direction direction,
            CallbackInfoReturnable<Boolean> result) {
        if (source instanceof CompoundContainer) {
            MandomTransfers.move(MandomTransfers.owner(source, slot), hopper);
        }
    }

    // The boolean return reports only complete pickups. Compare the remainder while
    // the entity still holds the untouched original, including when only one item fit.
    @ModifyExpressionValue(method = "addItem(Lnet/minecraft/world/Container;"
            + "Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;addItem("
                    + "Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;"
                    + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)"
                    + "Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack rotpMandom$vacuum(ItemStack remainder, Container destination, ItemEntity item) {
        if (remainder.getCount() < item.getItem().getCount()) {
            MandomTransfers.move(item, destination);
        }
        return remainder;
    }
}
