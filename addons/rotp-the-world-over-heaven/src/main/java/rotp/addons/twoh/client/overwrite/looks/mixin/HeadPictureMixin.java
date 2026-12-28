package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

/** Whether there is a head, a block or a pair of wings on a body. */
@Mixin({CustomHeadLayer.class, ElytraLayer.class})
abstract class HeadPictureMixin {
    @ModifyExpressionValue(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)"
                    + "Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$wearPicture(ItemStack worn) {
        return ItemPictures.of(worn);
    }
}
