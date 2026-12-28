package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(ArmorItem.class)
abstract class ArmorTransferMixin {
    @Inject(method = "dispenseArmor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setItemSlot("
                    + "Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V",
            shift = At.Shift.AFTER))
    private static void rotpMandom$equipped(BlockSource dispenser, ItemStack stack,
            CallbackInfoReturnable<Boolean> result, @Local LivingEntity target) {
        MandomTransfers.move(dispenser.blockEntity(), target);
    }
}
