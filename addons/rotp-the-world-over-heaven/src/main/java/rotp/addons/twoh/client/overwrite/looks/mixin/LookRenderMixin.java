package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.client.overwrite.ConversionCarrierView;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;

@Mixin(EntityRenderDispatcher.class)
abstract class LookRenderMixin {
    /** The game takes the shadows away while it draws an entity on a screen. */
    @Shadow private boolean shouldRenderShadow;

    /** What a being looks like may reach further than what it is, and of one who is in a thing only that is seen. */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void twoh$seeLook(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ,
            CallbackInfoReturnable<Boolean> result) {
        if (ConversionCarrierView.isInThing(entity)) result.setReturnValue(false);
        else if (LookRenderer.replaces(entity) && LookRenderer.isInView((EntityRenderDispatcher) (Object) this, (LivingEntity) entity, frustum,
                cameraX, cameraY, cameraZ)) result.setReturnValue(true);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), cancellable = true)
    private void twoh$drawLook(Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!LookRenderer.replaces(entity)) return;
        pose.pushPose();
        pose.translate(x, y, z);
        LookRenderer.draw((EntityRenderDispatcher) (Object) this, (LivingEntity) entity, yaw, partialTick, pose, buffers, light, shouldRenderShadow);
        pose.popPose();
        callback.cancel();
    }
}
