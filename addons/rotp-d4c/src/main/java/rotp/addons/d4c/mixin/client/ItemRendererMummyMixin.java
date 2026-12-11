package rotp.addons.d4c.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;

import org.spongepowered.asm.mixin.Mixin;

import rotp.addons.d4c.mummy.D4CMummyEquipment;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** A mummified vessel's held and worn items (every item a layer draws comes through here) keep their own textures. */
@Mixin(ItemRenderer.class)
abstract class ItemRendererMummyMixin {
    @WrapMethod(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II"
            + "Lnet/minecraft/client/resources/model/BakedModel;)V")
    private void rotpD4c$equipment(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose,
            MultiBufferSource buffer, int light, int overlay, BakedModel model, Operation<Void> original) {
        D4CMummyEquipment.around(() -> original.call(stack, context, leftHand, pose, buffer, light, overlay, model));
    }
}
