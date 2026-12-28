package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.entity.layers.HorseArmorLayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

@Mixin(HorseArmorLayer.class)
abstract class HorsePictureMixin {
    @ModifyExpressionValue(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/world/entity/animal/horse/Horse;FFFFFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/horse/Horse;getBodyArmorItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$wearPicture(ItemStack worn) {
        return ItemPictures.of(worn);
    }
}
