package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.entity.layers.WolfArmorLayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

@Mixin(WolfArmorLayer.class)
abstract class WolfPictureMixin {
    @ModifyExpressionValue(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/world/entity/animal/Wolf;FFFFFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/Wolf;getBodyArmorItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$wearPicture(ItemStack worn) {
        return ItemPictures.of(worn);
    }
}
