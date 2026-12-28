package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import rotp.addons.twoh.client.overwrite.fx.EraseFx;

/** Skip the complete dispatcher call, including the dead body's fire and shadow and paired shader hook scopes. */
@Mixin(EntityRenderDispatcher.class)
abstract class AnnihilationRenderMixin {
    @WrapMethod(method = "render")
    private void twoh$hideOriginal(Entity entity, double x, double y, double z, float yaw, float partial,
            PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        if (!EraseFx.hides(entity)) {
            original.call(entity, x, y, z, yaw, partial, pose, buffers, light);
        }
    }
}
