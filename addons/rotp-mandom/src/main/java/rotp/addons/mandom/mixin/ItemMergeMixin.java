package rotp.addons.mandom.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.MandomTransfers;

@Mixin(ItemEntity.class)
abstract class ItemMergeMixin {
    @Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;"
            + "Lnet/minecraft/world/item/ItemStack;)V", at = @At("RETURN"))
    private static void rotpMandom$merged(ItemEntity destination, ItemStack before,
            ItemEntity source, ItemStack remainder, CallbackInfo callback) {
        if (destination.getItem().getCount() > before.getCount()) {
            MandomTransfers.move(source, destination);
        }
    }
}
