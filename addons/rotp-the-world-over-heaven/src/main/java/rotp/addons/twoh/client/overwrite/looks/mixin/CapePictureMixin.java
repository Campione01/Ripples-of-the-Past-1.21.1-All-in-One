package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

/** A cape gives way to the wings that are seen. */
@Mixin(CapeLayer.class)
abstract class CapePictureMixin {
    @ModifyExpressionValue(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/AbstractClientPlayer;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)"
                    + "Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$wearPicture(ItemStack worn) {
        return ItemPictures.of(worn);
    }
}
