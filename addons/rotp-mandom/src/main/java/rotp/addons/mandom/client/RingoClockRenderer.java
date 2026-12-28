package rotp.addons.mandom.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.addons.mandom.MandomAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class RingoClockRenderer
        extends BlockEntityWithoutLevelRenderer {
    private static final ResourceLocation TEXTURE =
            MandomAddon.id("textures/item/ringo_layer.png");
    /** Lets the strap, 4.5 units wide, lie over an arm of 4 and its sleeve. */
    private static final float STRAP_SCALE = 1.1F;
    /** RingoClockModel: from the strap's middle to the face of the dial. */
    private static final float DIAL_FACE_UNITS = 2.5F;
    /** PlayerModel's arm, whose fist ends 10 units below the shoulder. */
    private static final float WRIST_UNITS = 7.5F;
    private static final float SHOULDER_X_UNITS = 5.0F;
    private static final float SHOULDER_Y_UNITS = 2.0F;
    /** AnimationUtils.bobModelPart at age 0, which vanilla leaves in the arm it draws. */
    private static final float ARM_REST_RADIANS = 0.1F;
    /** From about 120 on, the arm's shoulder end stays out of a 16:10 and a 16:9 view through the whole swing. */
    private static final float SWING_TURN_DEGREES = 125.0F;

    private final EntityModelSet entityModels;
    private RingoClockModel model;

    public RingoClockRenderer() {
        super(
                Minecraft.getInstance()
                        .getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
        entityModels = Minecraft.getInstance().getEntityModels();
    }

    @Override
    public void renderByItem(
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay) {
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);
        // models/item/ringo_clock.json sends every view except the hands to
        // the flat icon; seen from above this band reads as a maze.
        switch (displayContext) {
            case FIRST_PERSON_LEFT_HAND ->
                onTheArmBeforeTheEye(
                        poseStack, buffer, packedLight, HumanoidArm.LEFT);
            case FIRST_PERSON_RIGHT_HAND ->
                onTheArmBeforeTheEye(
                        poseStack, buffer, packedLight, HumanoidArm.RIGHT);
            case THIRD_PERSON_LEFT_HAND ->
                roundTheWrist(poseStack, 180.0F);
            case THIRD_PERSON_RIGHT_HAND ->
                roundTheWrist(poseStack, 0.0F);
            default -> poseStack.scale(1.6F, 1.6F, 1.6F);
        }
        RingoClockModel clockModel = model();
        clockModel.setupAnim(
                Minecraft.getInstance().level != null
                        ? Minecraft.getInstance().level.getGameTime()
                        : 0.0F);
        clockModel.render(
                poseStack,
                buffer.getBuffer(
                        RenderType.entityCutoutNoCull(TEXTURE)),
                packedLight,
                packedOverlay);
        poseStack.popPose();
    }

    private RingoClockModel model() {
        if (model == null) {
            model = new RingoClockModel(entityModels.bakeLayer(
                    RingoClockModel.LAYER_LOCATION));
        }
        return model;
    }

    /** The dial faces the player, the strap lies round their own arm, whose fist points to the middle of the view. */
    private static void onTheArmBeforeTheEye(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            HumanoidArm arm) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        poseStack.translate(side * -0.1F, 0.28F, 0.06F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F - side * 5.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(28.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(side * 78.0F));
        poseStack.translate(
                -DIAL_FACE_UNITS * STRAP_SCALE / 16.0F, 0.0F, 0.0F);
        renderOwnArm(poseStack, buffer, packedLight, arm);
        poseStack.scale(STRAP_SCALE, STRAP_SCALE, STRAP_SCALE);
    }

    /**
     * The swing of a held item would bring the arm's shoulder end into view.
     * The arm turns round the dial's axle meanwhile and comes from below.
     */
    private static float swingTurnDegrees(LocalPlayer player, HumanoidArm arm) {
        HumanoidArm swinging = player.swingingArm == InteractionHand.OFF_HAND
                ? player.getMainArm().getOpposite() : player.getMainArm();
        if (arm != swinging) {
            return 0.0F;
        }
        // The frame's own partial tick and the sine of ItemInHandRenderer.applyItemArmAttackTransform.
        float swing = player.getAttackAnim(Minecraft.getInstance()
                .getTimer().getGameTimeDeltaPartialTick(true));
        return SWING_TURN_DEGREES
                * Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
    }

    /**
     * Vanilla's bare first-person arm along the y axis, the wrist at the
     * origin and the outer side at x+, under the dial. Leaves the turn of a
     * blow in the pose, for the strap to follow.
     */
    private static void renderOwnArm(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            HumanoidArm arm) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null
                || minecraft.getCameraEntity() != player
                || player.isInvisible()
                || !(minecraft.getEntityRenderDispatcher().getRenderer(player)
                        instanceof PlayerRenderer renderer)) {
            return;
        }
        boolean right = arm == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;
        float middle = player.getSkin().model() == PlayerSkin.Model.SLIM
                ? 0.5F : 1.0F;
        poseStack.mulPose(Axis.XP.rotationDegrees(
                -side * swingTurnDegrees(player, arm)));
        poseStack.pushPose();
        if (right) {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        }
        poseStack.translate(
                side * middle / 16.0F, -WRIST_UNITS / 16.0F, 0.0F);
        // PlayerRenderer.renderHand turns the arm round its shoulder; take that back.
        poseStack.mulPose(Axis.ZP.rotation(-side * ARM_REST_RADIANS));
        poseStack.translate(
                side * SHOULDER_X_UNITS / 16.0F,
                -SHOULDER_Y_UNITS / 16.0F,
                0.0F);
        if (right) {
            renderer.renderRightHand(poseStack, buffer, packedLight, player);
        }
        else {
            renderer.renderLeftHand(poseStack, buffer, packedLight, player);
        }
        poseStack.popPose();
    }

    /** The strap lies round the forearm, 2.5 units above the fist's end, the dial on the outer side. */
    private static void roundTheWrist(
            PoseStack poseStack, float turnDegrees) {
        poseStack.translate(0.0F, -0.125F, 2.5F / 16.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(turnDegrees));
        poseStack.scale(STRAP_SCALE, STRAP_SCALE, STRAP_SCALE);
    }
}
