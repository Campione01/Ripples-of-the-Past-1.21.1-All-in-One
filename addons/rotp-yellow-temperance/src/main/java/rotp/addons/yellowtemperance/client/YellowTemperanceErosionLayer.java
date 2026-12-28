package rotp.addons.yellowtemperance.client;

import rotp.core.api.client.render.SkinOverlays;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * 1.16 ErosionLayer: the target's own posed model again, in the donor's patches of yellow, more of them with the
 * erosion's level. A layer runs inside the entity's transform, so the patches stay on the limbs. Match 1.16 HamonBurnLayer's
 * nearest sheet size once when each renderer is built.
 */
public final class YellowTemperanceErosionLayer<
        T extends LivingEntity,
        M extends EntityModel<T>> extends RenderLayer<T, M>
        implements FirstPersonModelLayer {
    private final ResourceLocation[] textures = new ResourceLocation[5];

    public YellowTemperanceErosionLayer(RenderLayerParent<T, M> parent, LayerDefinition body) {
        super(parent);
        // Renderers without an entity-id/main model layer keep the existing square sheet.
        int widthLog = body == null ? 6 : Mth.clamp(Mth.ceillog2(body.material.xTexSize), 6, 8);
        int heightLog = body == null ? 6 : Mth.clamp(Mth.ceillog2(body.material.yTexSize), widthLog - 1, widthLog);
        String folder = "textures/entity/layer/erosion/t" + (1 << widthLog) + "x" + (1 << heightLog) + "/";
        for (int i = 0; i < textures.length; ++i) {
            textures[i] = YellowTemperanceAddon.id(folder + (i + 1) + ".png");
        }
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        ResourceLocation texture = textureFor(entity);
        if (texture == null || entity.isInvisible()) {
            return;
        }
        getParentModel().renderToBuffer(
                poseStack,
                buffer.getBuffer(SkinOverlays.translucent(texture)),
                packedLight,
                LivingEntityRenderer.getOverlayCoords(entity, 0.0F));
    }

    @Override
    public void renderHandFirstPerson(
            HumanoidArm side,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int light,
            LivingEntity entity,
            LivingEntityRenderer<?, ?> entityRenderer,
            float partialTick) {
        if (entityRenderer.getModel() instanceof HumanoidModel<?> model) {
            ResourceLocation texture = textureFor(entity);
            if (texture != null) {
                FirstPersonModelLayer.defaultRender(
                        side,
                        poseStack,
                        buffer,
                        light,
                        entity,
                        model,
                        SkinOverlays.translucent(texture),
                        partialTick,
                        0xFFFFFFFF);
            }
        }
    }

    private ResourceLocation textureFor(LivingEntity entity) {
        MobEffectInstance erosion =
                entity.getEffect(YellowTemperanceAddon.EROSION);
        return erosion != null
                ? textures[Math.min(erosion.getAmplifier() / 2, 4)]
                : null;
    }
}
