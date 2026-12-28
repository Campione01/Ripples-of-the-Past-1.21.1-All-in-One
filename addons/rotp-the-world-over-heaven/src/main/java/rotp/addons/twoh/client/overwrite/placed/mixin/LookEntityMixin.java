package rotp.addons.twoh.client.overwrite.placed.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.placed.LookEntities;
import rotp.addons.twoh.client.overwrite.placed.PlacedLooks;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class LookEntityMixin {
    @WrapOperation(method = "setupAndRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;"
            + "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V"))
    private static void twoh$drawLook(BlockEntityRenderer<BlockEntity> renderer, BlockEntity entity, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, Operation<Void> original) {
        if (PlacedLooks.any() && LookEntities.isPicture(entity)) {
            LookEntities.draw(entity, pose, own -> original.call(renderer, entity, partialTick, own, buffers, light, overlay));
        }
        else original.call(renderer, entity, partialTick, pose, buffers, light, overlay);
    }
}
