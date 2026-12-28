package rotp.addons.twoh.client.overwrite.looks.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.renderer.entity.layers.LlamaDecorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WoolCarpetBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

/** What a llama wears is drawn by the colour of a carpet. */
@Mixin(LlamaDecorLayer.class)
abstract class LlamaPictureMixin {
    @Nullable
    @WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/world/entity/animal/horse/Llama;FFFFFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/horse/Llama;getSwag()Lnet/minecraft/world/item/DyeColor;"))
    private DyeColor twoh$wearPicture(Llama llama, Operation<DyeColor> color) {
        ItemStack worn = llama.getItemBySlot(EquipmentSlot.BODY);
        ItemStack picture = ItemPictures.of(worn);
        if (picture == worn) return color.call(llama);
        return Block.byItem(picture.getItem()) instanceof WoolCarpetBlock carpet ? carpet.getColor() : null;
    }
}
