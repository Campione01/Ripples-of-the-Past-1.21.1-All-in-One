package rotp.addons.lonesomeme.client;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.arm.ArmPose;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.api.client.render.BodyPartLayers;

/** Donor PlayerPartsRenderer: the player's own skinned parts and what is worn on them, with both part states put back after drawing. */
public final class PlayerPartsRenderer {
    private PlayerPartsRenderer() {}

    public interface NameTagRenderer {
        void rotp_lonesomeme$renderTravelNameTag(AbstractClientPlayer player, float partialTick, PoseStack poseStack,
                MultiBufferSource buffers, int light);
    }

    @Nullable
    public static PlayerModel<AbstractClientPlayer> getModel(AbstractClientPlayer player) {
        return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer
                ? renderer.getModel() : null;
    }

    private static ModelPart mainPart(PlayerModel<?> model, int piece) {
        return switch (piece) {
            case 0 -> model.head;
            case 1 -> model.body;
            case 2 -> model.rightArm;
            case 3 -> model.leftArm;
            case 4 -> model.rightLeg;
            default -> model.leftLeg;
        };
    }

    private static ModelPart overlayPart(PlayerModel<?> model, int piece) {
        return switch (piece) {
            case 0 -> model.hat;
            case 1 -> model.jacket;
            case 2 -> model.rightSleeve;
            case 3 -> model.leftSleeve;
            case 4 -> model.rightPants;
            default -> model.leftPants;
        };
    }

    private static BodyPartLayers.Part wornPart(int piece) {
        return switch (piece) {
            case 0 -> BodyPartLayers.Part.HEAD;
            case 1 -> BodyPartLayers.Part.BODY;
            case 2 -> BodyPartLayers.Part.RIGHT_ARM;
            case 3 -> BodyPartLayers.Part.LEFT_ARM;
            case 4 -> BodyPartLayers.Part.RIGHT_LEG;
            default -> BodyPartLayers.Part.LEFT_LEG;
        };
    }

    private record PartState(ModelPart part, float x, float y, float z, float xRot, float yRot, float zRot,
            float xScale, float yScale, float zScale, boolean visible) {
        static PartState of(ModelPart part) {
            return new PartState(part, part.x, part.y, part.z, part.xRot, part.yRot, part.zRot,
                    part.xScale, part.yScale, part.zScale, part.visible);
        }

        void restore() {
            part.setPos(x, y, z);
            part.setRotation(xRot, yRot, zRot);
            part.xScale = xScale;
            part.yScale = yScale;
            part.zScale = zScale;
            part.visible = visible;
        }
    }

    private static void drawPart(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player, ModelPart main,
            ModelPart overlay, BodyPartLayers.Part worn, PoseStack poseStack, MultiBufferSource buffers, int light,
            float partialTick) {
        PartState mainState = PartState.of(main);
        PartState overlayState = PartState.of(overlay);
        try {
            main.setPos(0.0F, 0.0F, 0.0F);
            main.setRotation(0.0F, 0.0F, 0.0F);
            main.xScale = main.yScale = main.zScale = 1.0F;
            overlay.copyFrom(main);
            main.visible = true;
            overlay.visible = BodyPartLayers.showsOuterLayer(player, worn);
            VertexConsumer vertices = buffers.getBuffer(model.renderType(player.getSkin().texture()));
            main.render(poseStack, vertices, light, OverlayTexture.NO_OVERLAY);
            overlay.render(poseStack, vertices, light, OverlayTexture.NO_OVERLAY);
            BodyPartLayers.render(player, worn, poseStack, buffers, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, partialTick);
        }
        finally {
            mainState.restore();
            overlayState.restore();
        }
    }

    static Vec3 renderTravel(AbstractClientPlayer player, BodyTravelEffect effect, PlayerModel<AbstractClientPlayer> model,
            float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        Vec3 feet = lerpPos(player, partialTick);
        float ticks = effect.tickCount + partialTick;
        Quaternionf bodyRotation = Axis.YP.rotationDegrees(180.0F - effect.getYaw());
        Vec3 headTop = Vec3.ZERO;
        for (int i = 0; i < BodyTravelEffect.PIECES; i++) {
            BodyTravelEffect.PieceState state = effect.getPieceState(i, ticks);
            Matrix4f piecePose = travelPiecePose(state.pivotPos.subtract(feet), bodyRotation, state);
            poseStack.pushPose();
            try {
                poseStack.mulPose(piecePose);
                drawPart(model, player, mainPart(model, i), overlayPart(model, i), wornPart(i), poseStack, buffers, light,
                        partialTick);
            }
            finally {
                poseStack.popPose();
            }
            if (i == 0) headTop = headTop(piecePose);
        }
        return headTop;
    }

    static Matrix4f travelPiecePose(Vec3 pivot, Quaternionf bodyRotation, BodyTravelEffect.PieceState state) {
        return new Matrix4f().translation((float) pivot.x, (float) pivot.y, (float) pivot.z)
                .rotate(bodyRotation).scale(-1.0F, -1.0F, 1.0F)
                .rotate(new Quaternionf().rotationZYX(state.zRot, state.yRot, state.xRot));
    }

    static Vec3 headTop(Matrix4f piecePose) {
        return new Vec3(piecePose.transformPosition(0.0F, -8.0F / 16.0F, 0.0F, new Vector3f()));
    }

    /** The main arm with its palm at the origin of the pose, pointing there from behind. */
    public static void renderArm(AbstractClientPlayer player, float yawDeg, float pitchDeg, PoseStack poseStack,
            MultiBufferSource buffers, int light, float partialTick) {
        PlayerModel<AbstractClientPlayer> model = getModel(player);
        if (model == null) return;
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg - 90.0F));
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        poseStack.translate((left ? -1 : 1) / 16.0F, -ArmPose.PALM_BLOCKS, 0.0F);
        drawPart(model, player, left ? model.leftArm : model.rightArm, left ? model.leftSleeve : model.rightSleeve,
                left ? BodyPartLayers.Part.LEFT_ARM : BodyPartLayers.Part.RIGHT_ARM, poseStack, buffers, light, partialTick);
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            // The arm part was drawn at the origin with no rotation, so its own transform is the identity here.
            poseStack.pushPose();
            poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            poseStack.translate((left ? -1 : 1) / 16.0F, 0.125F, -0.625F);
            ItemDisplayContext context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                    : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            Minecraft.getInstance().getItemRenderer().renderStatic(player, held, context, left, poseStack, buffers,
                    player.level(), light, OverlayTexture.NO_OVERLAY, player.getId() + context.ordinal());
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    public static Vec3 lerpPos(Entity entity, float partialTick) {
        return new Vec3(Mth.lerp(partialTick, entity.xo, entity.getX()), Mth.lerp(partialTick, entity.yo, entity.getY()),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
    }
}
