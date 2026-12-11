package rotp.addons.bdth.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostObjectType;
import rotp.core.client.ClientGlobals;

public class GhostObjectRenderer extends EntityRenderer<GhostObjectEntity> {
    public static final ResourceLocation WHITE = BdthAddon.id("textures/entity/ghost_white.png");

    public GhostObjectRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(GhostObjectEntity entity, float yaw, float partialTick, PoseStack matrix, MultiBufferSource buffer, int light) {
        GhostObjectType type = entity.getGhostType();
        if (type == null || !ClientGlobals.canSeeStands) {
            return;
        }
        float age = entity.tickCount + partialTick;
        matrix.pushPose();
        matrix.translate(0.0, 0.03 * Mth.sin(age * 0.1F), 0.0);
        matrix.mulPose(Axis.YP.rotationDegrees(180.0F - Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
        float alpha = 0.55F + 0.1F * Mth.sin(age * 0.15F);
        GhostBoxRenderer.render(matrix, buffer.getBuffer(RenderType.entityTranslucent(WHITE)), type.getShape(), light, alpha, 1.15F);
        matrix.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(GhostObjectEntity entity) {
        return WHITE;
    }
}
