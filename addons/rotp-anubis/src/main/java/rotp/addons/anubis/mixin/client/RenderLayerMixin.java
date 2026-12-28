package rotp.addons.anubis.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.mob.client.SwordBody;

/** What drowned, strays and bogged wear is a model of its own that poses itself: without this their sleeves would stay behind. */
@Mixin(RenderLayer.class)
abstract class RenderLayerMixin {
    @Inject(method = "coloredCutoutModelCopyLayerRender",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V",
                    shift = At.Shift.AFTER))
    private static void anubis$dressBehindSword(EntityModel<?> body, EntityModel<?> clothes, ResourceLocation texture, PoseStack stack,
            MultiBufferSource buffers, int light, LivingEntity being, float limbSwing, float limbSwingAmount, float ageInTicks, float headYaw,
            float headPitch, float partialTick, int color, CallbackInfo ci) {
        SwordBody.dress(being, body, clothes);
    }
}
