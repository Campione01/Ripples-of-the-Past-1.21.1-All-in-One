package rotp.addons.mandom.client.rewind;

import org.joml.Quaternionf;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.presentation.RewindPalette;
import rotp.addons.mandom.presentation.RewindPath;
import rotp.addons.mandom.presentation.RewindTimeline;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Three translucent grey-white afterimages of the user where he stood two seconds, four seconds and the moment
 * before the rewind; they flow back along his path into his body within 0.4 s. Drawn from the module's own player
 * models in a still pose (no shared model state is touched), with the skin route's tint, and never for a user the
 * viewer cannot see. In first person they thin out before they reach the eye.
 */
final class MandomRewindAfterimages {
    private static final ResourceLocation TEXTURE = MandomAddon.id("textures/entity/rewind_afterimage.png");
    private static final RenderType TYPE = RenderType.entityTranslucentCull(TEXTURE);
    /** PlayerRenderer's own scale and LivingEntityRenderer's model offset. */
    private static final float PLAYER_SCALE = 0.9375F;
    private static final float MODEL_OFFSET = -1.501F;
    private static final float NEAR_EYE = 0.8F;
    private static final float NEAR_FADE = 1.6F;

    private static PlayerModel<AbstractClientPlayer> wide;
    private static PlayerModel<AbstractClientPlayer> slim;
    private static final PoseStack POSE = new PoseStack();
    private static final Quaternionf TURN = new Quaternionf();
    private static final float[] POINT = new float[RewindPath.FLOATS_PER_POINT];

    private MandomRewindAfterimages() {}

    static void bake(EntityModelSet models) {
        wide = stillModel(models.bakeLayer(ModelLayers.PLAYER), false);
        slim = stillModel(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    private static PlayerModel<AbstractClientPlayer> stillModel(ModelPart root, boolean slimArms) {
        PlayerModel<AbstractClientPlayer> model = new PlayerModel<>(root, slimArms);
        // One shell, no outer skin layer over it: overlapping translucent layers would read as a second body.
        model.young = false;
        model.hat.visible = false;
        model.jacket.visible = false;
        model.leftSleeve.visible = false;
        model.rightSleeve.visible = false;
        model.leftPants.visible = false;
        model.rightPants.visible = false;
        return model;
    }

    static void release() {
        wide = null;
        slim = null;
    }

    static void render(
            RewindEcho echo, float age, Entity entity, Player viewer, boolean firstPersonSelf, PoseStack.Pose base,
            double cameraX, double cameraY, double cameraZ, MultiBufferSource.BufferSource buffers) {
        float alpha = RewindTimeline.afterimageAlpha(age);
        if (alpha <= 0.0F || !(entity instanceof AbstractClientPlayer player) || player.isInvisibleTo(viewer)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model =
                player.getSkin().model() == PlayerSkin.Model.SLIM ? slim : wide;
        if (model == null) {
            return;
        }
        int rgb = RewindPalette.afterimage(echo.route);
        float scale = player.getScale() * PLAYER_SCALE;
        VertexConsumer consumer = buffers.getBuffer(TYPE);
        for (int i = 0; i < RewindTimeline.AFTERIMAGE_AGE_TICKS.length; i++) {
            float start = RewindTimeline.afterimageStart(i, echo.span, echo.points);
            RewindPath.sample(echo.path, echo.points,
                    RewindTimeline.afterimageAt(start, echo.points, age), POINT);
            double x = echo.landingX + POINT[0];
            double y = echo.landingY + POINT[1];
            double z = echo.landingZ + POINT[2];
            float shown = alpha;
            if (firstPersonSelf) {
                double dx = x - cameraX;
                double dy = y + player.getEyeHeight() - cameraY;
                double dz = z - cameraZ;
                float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                shown *= RewindPath.clamp01((distance - NEAR_EYE) / NEAR_FADE);
            }
            int a = (int) (shown * 255.0F);
            if (a < 4) {
                continue;
            }
            PoseStack.Pose pose = POSE.last();
            pose.pose().set(base.pose());
            pose.normal().set(base.normal());
            POSE.translate(x - cameraX, y - cameraY, z - cameraZ);
            POSE.mulPose(TURN.rotationY((float) Math.toRadians(180.0F - POINT[3])));
            POSE.scale(-scale, -scale, scale);
            POSE.translate(0.0F, MODEL_OFFSET, 0.0F);
            model.renderToBuffer(POSE, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, a << 24 | rgb);
        }
        buffers.endBatch(TYPE);
    }
}
