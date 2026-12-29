package rotp.addons.milagroman.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import rotp.addons.milagroman.MilagroSpirit;
import rotp.addons.milagroman.MilagromanAddon;

/** Milagro Man: he fades in and out and only his arms move, as in the original. */
final class SpiritRenderer extends EntityRenderer<MilagroSpirit> {
    private static final ResourceLocation TEXTURE = MilagromanAddon.id("textures/entity/milagro_spirit.png");
    private static final float FADE_TICKS = 12.0F;
    private static final float SHADOW_BLOCKS = 0.3F;
    private static final float ARMS_AHEAD_DEGREES = 15.0F;
    private static final float ARMS_OUT_DEGREES = 8.0F;
    private static final float ARMS_SWAY_DEGREES = 5.0F;
    /** Where a body of 24 units above its feet has its origin, as LivingEntityRenderer has it. */
    private static final float BODY_ORIGIN_BLOCKS = 1.501F;

    SpiritRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = SHADOW_BLOCKS;
    }

    @Override
    public void render(MilagroSpirit spirit, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = spirit.tickCount + partialTick;
        float shown = Mth.clamp(Math.min(age, MilagroSpirit.LIFE_TICKS - age) / FADE_TICKS, 0.0F, 1.0F);
        ModelPart model = BoxModels.get(BoxModels.SPIRIT);
        if (model != null && shown > 0.02F) {
            pose.pushPose();
            stand(pose, Mth.rotLerp(partialTick, spirit.yRotO, spirit.getYRot()));
            pose.translate(0.0F, Mth.sin(age * 0.08F) * 0.4F / 16.0F, 0.0F);
            pose(model, age);
            model.render(pose, buffers.getBuffer(RenderType.entityTranslucent(TEXTURE)), light, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.color((int) (shown * 255.0F), 255, 255, 255));
            pose.popPose();
        }
        super.render(spirit, entityYaw, partialTick, pose, buffers, light);
    }

    /** From the feet of an entity into the space its model is made in. */
    static void stand(PoseStack pose, float yawDegrees) {
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - yawDegrees));
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.translate(0.0F, -BODY_ORIGIN_BLOCKS, 0.0F);
    }

    static void pose(ModelPart model, float age) {
        ModelPart torso = model.getChild("root").getChild("body").getChild("torso");
        float sway = Mth.sin(age * 0.1F) * ARMS_SWAY_DEGREES;
        turn(torso.getChild("leftArm"), -ARMS_AHEAD_DEGREES + sway, -ARMS_OUT_DEGREES);
        turn(torso.getChild("rightArm"), -ARMS_AHEAD_DEGREES - sway, ARMS_OUT_DEGREES);
    }

    private static void turn(ModelPart arm, float xDegrees, float zDegrees) {
        arm.xRot = xDegrees * Mth.DEG_TO_RAD;
        arm.zRot = zDegrees * Mth.DEG_TO_RAD;
    }

    @Override
    public ResourceLocation getTextureLocation(MilagroSpirit spirit) {
        return TEXTURE;
    }
}
