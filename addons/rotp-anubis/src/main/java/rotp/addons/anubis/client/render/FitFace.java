package rotp.addons.anubis.client.render;

import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The face of whoever the sword has taken: the skin's own texels once more, darker and warmer, on the skin's own grid, and lids that
 * press down toward the nose. The eyes stay as they are. Of all Stands only Silver Chariot shows it, by a light in its visor.
 */
final class FitFace {
    private static final int LAYER_ORDER = 90;
    private static final float UNIT_BLOCKS = 1 / 16F;

    /**
     * How the face lies on the skins of a kind: all are eight texels wide, and whatever has more than eight rows has them on top.
     *
     * @param moreRows above the eight that all have
     * @param pictureRows how high the whole skin is
     */
    private record Head(int moreRows, int pictureRows) {}

    private static final Head OF_PLAYERS = new Head(0, 64);
    private static final Head OF_SKELETONS = new Head(0, 32);
    private static final Head OF_VILLAGERS = new Head(2, 64);
    /** Whoever is missing here has another head, on which this would lie beside the eyes. */
    private static final Map<EntityType<?>, Head> HEADS = Map.ofEntries(
            Map.entry(EntityType.PLAYER, OF_PLAYERS), Map.entry(EntityType.ZOMBIE, OF_PLAYERS),
            Map.entry(EntityType.HUSK, OF_PLAYERS), Map.entry(EntityType.DROWNED, OF_PLAYERS),
            Map.entry(EntityType.SKELETON, OF_SKELETONS), Map.entry(EntityType.STRAY, OF_SKELETONS),
            Map.entry(EntityType.WITHER_SKELETON, OF_SKELETONS),
            Map.entry(EntityType.VILLAGER, OF_VILLAGERS), Map.entry(EntityType.PILLAGER, OF_VILLAGERS),
            Map.entry(EntityType.VINDICATOR, OF_VILLAGERS), Map.entry(EntityType.EVOKER, OF_VILLAGERS));

    private static final int PICTURE_COLUMNS = 64;
    /** Where the face begins on a skin, and how wide and how far before the middle of the neck it is, all in texels. */
    private static final int FACE_COLUMN = 8;
    private static final int FACE_ROW = 8;
    private static final int FACE_COLUMNS = 8;
    private static final float HALF_A_HEAD_UNITS = 4;
    private static final float TOP_ABOVE_NECK_UNITS = 8;

    /** How deep the shade is in the end, in per cent, as one sees a face from the front. */
    private static final int[][] FRONT = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 10, 10, 0, 0, 0},
            {30, 45, 10, 30, 30, 10, 45, 30},
            {45, 60, 80, 65, 65, 80, 60, 45},
            {50, 0, 0, 75, 75, 0, 0, 50},
            {30, 50, 40, 55, 55, 40, 50, 30},
            {20, 10, 20, 0, 0, 20, 10, 20},
            {10, 0, 0, 0, 0, 0, 0, 10}};
    /** On either side of the head, in the columns that come after the face, by row. */
    private static final int[][] SIDE = {{}, {}, {30, 15}, {45, 20}, {50, 25}, {30, 15}, {20, 10}, {}};
    /** What is left of red, green and blue where it is deepest. */
    private static final float[] DEEPEST = {0.46F, 0.30F, 0.26F};
    private static final float SHADE_BEFORE_UNITS = 0.02F;

    private static final int EYE_ROW = 4;
    private static final int[] OUTER_EYES = {1, 6};
    private static final int[] INNER_EYES = {2, 5};
    /** How much of an eye the lid covers in each step. The slant is what makes the face; level lids look sleepy. */
    private static final float[] OUTER_LID = {0, 0, 0.25F};
    private static final float[] INNER_LID = {0, 0.25F, 0.5F};
    private static final float LID_BEFORE_UNITS = 0.03F;
    private static final float LID_TONE = 0.85F;

    /** In the visor of Silver Chariot, from the pivot of the bone its eyes hang on: the middle of each, and how they slant. */
    private static final float VISOR_EYE_X_UNITS = 2;
    private static final float VISOR_EYE_Y_UNITS = -3.5F;
    private static final float VISOR_EYE_Z_UNITS = -4.47F;
    private static final float VISOR_EYE_SLANTS_DEGREES = 5;
    private static final int VISOR_INNER_RGB = 0xFFDF7A;
    private static final int VISOR_OUTER_RGB = 0xF09A24;

    private FitFace() {}

    static void register() {
        LivingEntityRenderLayerExtensions.register(AnubisAddon.id("fit_face"), LAYER_ORDER, FitFace::draw);
    }

    private static void draw(LivingEntityRenderLayerContext context) {
        LivingEntity body = context.entity();
        Mood mood = Moods.known(body);
        if (mood == null) {
            return;
        }
        if (body instanceof StandEntity stand) {
            if (mood.phase() == WillPhase.FIT && stand.getStandType().equals(ModStands.SILVER_CHARIOT.getId()) && SwordHand.of(stand) != null) {
                lightInVisor(context, stand);
            }
            return;
        }
        int step = mood.faceDarkness(FxTime.partialOf(body));
        Head head = step == 0 || body.isInvisible() ? null : HEADS.get(body.getType());
        EntityModel<?> model = head == null ? null : BodyFrame.modelOf(body);
        if (model instanceof HeadedModel headed && headed.getHead().visible) {
            PoseStack pose = context.poseStack();
            BodyFrame.toHead(model, headed.getHead(), pose);
            ResourceLocation skin = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(body).getTextureLocation(body);
            Painter painter = new Painter(context.getBuffer(RenderType.entityCutoutNoCullZOffset(skin)), pose.last(), head,
                    context.packedLight(), LivingEntityRenderer.getOverlayCoords(body, 0));
            paint(painter, step);
        }
    }

    private static void paint(Painter painter, int step) {
        float share = (float) step / Mood.FACE_DARK;
        for (int row = 0; row < FRONT.length; row++) {
            for (int column = 0; column < FACE_COLUMNS; column++) {
                shade(painter, column, row, FRONT[row][column] / 100F * share);
            }
            for (int i = 0; i < SIDE[row].length; i++) {
                float deep = SIDE[row][i] / 100F * share;
                shade(painter, -1 - i, row, deep);
                shade(painter, FACE_COLUMNS + i, row, deep);
            }
        }
        lids(painter, OUTER_EYES, OUTER_LID[step - 1], share);
        lids(painter, INNER_EYES, INNER_LID[step - 1], share);
    }

    private static void shade(Painter painter, int column, int row, float deep) {
        if (deep > 0) {
            painter.texel(column, row, row + 1, row, SHADE_BEFORE_UNITS, tint(deep, 1));
        }
    }

    /** What is right above the eye comes down over it. */
    private static void lids(Painter painter, int[] eyes, float covered, float share) {
        if (covered <= 0) {
            return;
        }
        for (int column : eyes) {
            painter.texel(column, EYE_ROW, EYE_ROW + covered, EYE_ROW - covered, LID_BEFORE_UNITS,
                    tint(FRONT[EYE_ROW - 1][column] / 100F * share, LID_TONE));
        }
    }

    private static int tint(float deep, float tone) {
        return FastColor.ARGB32.colorFromFloat(1, tone * (1 - deep * (1 - DEEPEST[0])), tone * (1 - deep * (1 - DEEPEST[1])),
                tone * (1 - deep * (1 - DEEPEST[2])));
    }

    /**
     * Puts texels of a skin on its head once more, a little before it.
     *
     * @param pose in the space of the head
     */
    private record Painter(VertexConsumer to, PoseStack.Pose pose, Head head, int light, int overlay) {
        /**
         * @param column 0 to 7 on the face as one sees it; less is on the side to the left of that, more on the one to the right
         * @param top rows from the top of the face, as {@code bottom}
         * @param topOfPicture the row of the skin that is shown at {@code top}
         */
        void texel(int column, float top, float bottom, float topOfPicture, float beforeUnits, int argb) {
            float bottomOfPicture = topOfPicture + bottom - top;
            corner(column, column, top, topOfPicture, beforeUnits, argb);
            corner(column, column + 1, top, topOfPicture, beforeUnits, argb);
            corner(column, column + 1, bottom, bottomOfPicture, beforeUnits, argb);
            corner(column, column, bottom, bottomOfPicture, beforeUnits, argb);
        }

        /** The picture runs round the head: from the back over one side, the face and the other side. */
        private void corner(int column, int border, float row, float rowOfPicture, float beforeUnits, int argb) {
            int side = column < 0 ? -1 : column < FACE_COLUMNS ? 0 : 1;
            float x = side == 0 ? border - HALF_A_HEAD_UNITS : side * (HALF_A_HEAD_UNITS + beforeUnits);
            float z = side == 0 ? -HALF_A_HEAD_UNITS - beforeUnits : -HALF_A_HEAD_UNITS + (side < 0 ? -border : border - FACE_COLUMNS);
            to.addVertex(pose, x * UNIT_BLOCKS, (row - TOP_ABOVE_NECK_UNITS) * UNIT_BLOCKS, z * UNIT_BLOCKS).setColor(argb)
                    .setUv((float) (FACE_COLUMN + border) / PICTURE_COLUMNS, (FACE_ROW + head.moreRows + rowOfPicture) / head.pictureRows)
                    .setOverlay(overlay).setLight(light).setNormal(pose, side, 0, side == 0 ? -1 : 0);
        }
    }

    private static void lightInVisor(LivingEntityRenderLayerContext context, StandEntity stand) {
        StandEntityRenderState seen = RenderStateCrutches.currentStandEntityRenderState;
        if (seen == null || seen.alpha <= 0 || seen.obstructionRenderMode != StandEntityRenderState.ObstructionRenderMode.NONE
                || !(BodyFrame.modelOf(stand) instanceof StandEntityModel<?, ?> model) || model.head_rot == null) {
            return;
        }
        PoseStack pose = context.poseStack();
        if (!BodyFrame.toPart(((Model_1_21_2plus) model).jojo_ripples$root(), model.head_rot, pose)) {
            return;
        }
        pose.scale(UNIT_BLOCKS, UNIT_BLOCKS, UNIT_BLOCKS);
        VertexConsumer to = context.getBuffer(seen.alpha < 1 ? AnubisRenderTypes.VEIL : AnubisRenderTypes.TEXELS);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * VISOR_EYE_X_UNITS, VISOR_EYE_Y_UNITS, VISOR_EYE_Z_UNITS);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * VISOR_EYE_SLANTS_DEGREES));
            visorTexel(to, pose.last(), -side, Tones.argb(VISOR_INNER_RGB, seen.alpha), context.packedLight());
            visorTexel(to, pose.last(), side, Tones.argb(VISOR_OUTER_RGB, seen.alpha), context.packedLight());
            pose.popPose();
        }
    }

    /** One of the two texels of an eye. @param toX the side of its middle on which it lies, 1 or -1 */
    private static void visorTexel(VertexConsumer to, PoseStack.Pose pose, int toX, int argb, int light) {
        for (float[] corner : new float[][] {{0, -0.5F}, {toX, -0.5F}, {toX, 0.5F}, {0, 0.5F}}) {
            // Lit from above, so that its tone is the one it has here: a light has no shaded side.
            to.addVertex(pose, corner[0], corner[1], 0).setColor(argb).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(Tones.atLeast(light, 15)).setNormal(0, 1, 0);
        }
    }
}
