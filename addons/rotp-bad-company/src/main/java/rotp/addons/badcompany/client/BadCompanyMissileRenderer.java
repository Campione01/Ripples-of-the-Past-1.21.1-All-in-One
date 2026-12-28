package rotp.addons.badcompany.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.addons.badcompany.BadCompanyAddon;
import rotp.addons.badcompany.entity.BadCompanyMissileEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class BadCompanyMissileRenderer
        extends BadCompanyProjectileRenderer<
                BadCompanyMissileEntity> {
    private static final ResourceLocation TEXTURE =
            BadCompanyAddon.id(
                    "textures/entity/damaging/misile.png");

    public BadCompanyMissileRenderer(
            EntityRendererProvider.Context context) {
        super(
                context,
                new BadCompanyMissileModel(
                        context.bakeLayer(
                                BadCompanyMissileModel.LAYER)));
    }

    @Override
    protected void transformModel(PoseStack poseStack, float yaw, float pitch) {
        // The model nose is -Z. Flip to the game's +Z forward axis before pitch and yaw.
        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.scale(1.0F, -1.0F, -1.0F);
    }

    @Override
    public ResourceLocation getTextureLocation(
            BadCompanyMissileEntity entity) {
        return BadCompanyVisuals.texture(entity, TEXTURE);
    }
}
