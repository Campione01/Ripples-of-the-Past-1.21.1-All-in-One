package rotp.addons.bdth.client.render;

import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.core.client.ClientGlobals;

/** The crack: a seeded 12-segment strip, a glowing pale edge behind a dark core. */
public class GhostCrackRenderer extends EntityRenderer<GhostCrackEntity> {
    private static final int SEGMENTS = 12;
    private static final float HEIGHT = 2.0F;
    private static final int FULL_BRIGHT = LightTexture.pack(15, 15);

    public GhostCrackRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(GhostCrackEntity crack, float yaw, float partialTick, PoseStack matrix, MultiBufferSource buffer, int light) {
        // the room's own exit is seen by everyone inside; any other crack only by those who can see Stands
        if (!(ClientGlobals.canSeeStands || crack.isRoomExit() && crack.level().dimension() == BdthAddon.GHOST_ROOM)) {
            return;
        }
        Random random = new Random((long) crack.getId() * 7919L + 13L);
        float[] centre = new float[SEGMENTS + 1];
        float[] half = new float[SEGMENTS + 1];
        for (int i = 0; i <= SEGMENTS; ++i) {
            centre[i] = (random.nextFloat() - 0.5F) * 0.22F;
            half[i] = 0.025F + 0.08F * Mth.sin((float) Math.PI * i / SEGMENTS) * (0.6F + 0.4F * random.nextFloat());
        }
        float pulse = 0.5F + 0.2F * Mth.sin((crack.tickCount + partialTick) * 0.12F);
        matrix.pushPose();
        matrix.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, crack.yRotO, crack.getYRot())));
        VertexConsumer vb = buffer.getBuffer(RenderType.entityTranslucent(GhostObjectRenderer.WHITE));
        PoseStack.Pose pose = matrix.last();
        strip(vb, pose, centre, half, 0.045F, 0.0F, 200, 235, 255, (int) (pulse * 255.0F), FULL_BRIGHT);
        strip(vb, pose, centre, half, 0.0F, 0.004F, 4, 4, 8, 250, light);
        matrix.popPose();
    }

    private static void strip(VertexConsumer vb, PoseStack.Pose pose, float[] centre, float[] half, float grow, float z,
            int r, int g, int b, int a, int light) {
        for (int i = 0; i < SEGMENTS; ++i) {
            float y0 = HEIGHT * i / SEGMENTS;
            float y1 = HEIGHT * (i + 1) / SEGMENTS;
            float l0 = centre[i] - half[i] - grow;
            float r0 = centre[i] + half[i] + grow;
            float l1 = centre[i + 1] - half[i + 1] - grow;
            float r1 = centre[i + 1] + half[i + 1] + grow;
            GhostBoxRenderer.vertex(pose, vb, l0, y0, z, r, g, b, a, light, 0.0F, 0.0F, 1.0F);
            GhostBoxRenderer.vertex(pose, vb, r0, y0, z, r, g, b, a, light, 0.0F, 0.0F, 1.0F);
            GhostBoxRenderer.vertex(pose, vb, r1, y1, z, r, g, b, a, light, 0.0F, 0.0F, 1.0F);
            GhostBoxRenderer.vertex(pose, vb, l1, y1, z, r, g, b, a, light, 0.0F, 0.0F, 1.0F);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(GhostCrackEntity crack) {
        return GhostObjectRenderer.WHITE;
    }
}
