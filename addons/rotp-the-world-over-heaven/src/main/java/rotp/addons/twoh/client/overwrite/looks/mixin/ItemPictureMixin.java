package rotp.addons.twoh.client.overwrite.looks.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

/** In a hand, in a slot, on the ground, in a frame and in the air: all of them ask for the model and draw it here. */
@Mixin(ItemRenderer.class)
abstract class ItemPictureMixin {
    @ModifyVariable(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II"
            + "Lnet/minecraft/client/resources/model/BakedModel;)V", at = @At("HEAD"), argsOnly = true)
    private ItemStack twoh$drawPicture(ItemStack stack) {
        return ItemPictures.of(stack);
    }

    @WrapMethod(method = "getModel(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/entity/LivingEntity;I)Lnet/minecraft/client/resources/model/BakedModel;")
    private BakedModel twoh$askPicture(ItemStack stack, @Nullable Level level, @Nullable LivingEntity holder, int seed,
            Operation<BakedModel> original) {
        ItemStack picture = ItemPictures.of(stack);
        return picture == stack ? original.call(stack, level, holder, seed)
                : ItemPictures.whileUsed(stack, picture, holder, () -> original.call(picture, level, holder, seed));
    }
}
