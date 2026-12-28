package rotp.addons.anubis.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.client.render.RestingArm;
import rotp.addons.anubis.mob.client.SwordBody;

/**
 * Zombies and skeletons set their arms after the core's callback for humanoids has had its say, and illagers and villagers have none.
 * And a Stand's model may draw a stance of its own that no clip can take the place of.
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    @Shadow
    protected EntityModel<?> model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V",
                    shift = At.Shift.AFTER))
    private void anubis$poseBehindSword(LivingEntity being, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers,
            int light, CallbackInfo ci) {
        SwordBody.pose(being, model, stack, partialTick);
        RestingArm.pose(being, model);
    }
}
