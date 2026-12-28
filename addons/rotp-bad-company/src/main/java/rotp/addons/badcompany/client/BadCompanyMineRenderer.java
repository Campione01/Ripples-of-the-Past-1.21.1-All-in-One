package rotp.addons.badcompany.client;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.badcompany.BadCompanyAddon;
import rotp.addons.badcompany.entity.BadCompanyMineEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class BadCompanyMineRenderer
        extends BadCompanyProjectileRenderer<BadCompanyMineEntity> {
    private static final ResourceLocation TEXTURE =
            BadCompanyAddon.id(
                    "textures/entity/damaging/bad_mine.png");

    public BadCompanyMineRenderer(
            EntityRendererProvider.Context context) {
        super(
                context,
                new BadCompanyMineModel(
                        context.bakeLayer(
                                BadCompanyMineModel.LAYER)));
    }

    @Override
    protected void transformModel(PoseStack poseStack, float yaw, float pitch) {
        // The bottom faces already lie at model y=0, independent of the flight angles.
        poseStack.scale(0.3333F, -0.3333F, -0.3333F);
    }

    @Override
    public ResourceLocation getTextureLocation(
            BadCompanyMineEntity entity) {
        return BadCompanyVisuals.texture(entity, TEXTURE);
    }
}
