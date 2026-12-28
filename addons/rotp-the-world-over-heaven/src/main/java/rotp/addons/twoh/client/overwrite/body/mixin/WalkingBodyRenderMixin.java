package rotp.addons.twoh.client.overwrite.body.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.client.overwrite.body.WalkingBodyRenderer;

@Mixin(EntityRenderDispatcher.class)
abstract class WalkingBodyRenderMixin {
    /** The game takes the shadows away while it draws an entity on a screen. */
    @Shadow private boolean shouldRenderShadow;

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void twoh$seeWalkingBlock(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ,
            CallbackInfoReturnable<Boolean> result) {
        if (WalkingBodyRenderer.replaces(entity)) {
            result.setReturnValue(WalkingBodyRenderer.isInView(entity, frustum, cameraX, cameraY, cameraZ));
        }
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), cancellable = true)
    private void twoh$drawWalkingBlock(Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!WalkingBodyRenderer.replaces(entity)) return;
        pose.pushPose();
        pose.translate(x, y, z);
        WalkingBodyRenderer.draw(entity, yaw, partialTick, pose, buffers, light, shouldRenderShadow);
        pose.popPose();
        callback.cancel();
    }
}
