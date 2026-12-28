package rotp.addons.sbrextras.mixin.explosives;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.client.explosives.BeltLayer;
import rotp.core.client.entityrender.entities.SimpleEntityRenderer;

@Mixin(value = SimpleEntityRenderer.class, remap = false)
abstract class ScaryBeltLayerMixin {
    @Inject(method = "doRender", at = @At("TAIL"))
    private void extras$minionBelt(Entity entity, EntityModel<?> model, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (entity instanceof LivingEntity living) BeltLayer.minion(living, model, poses, buffers, light);
    }
}
