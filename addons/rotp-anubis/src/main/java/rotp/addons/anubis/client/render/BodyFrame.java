package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;

/**
 * Where the parts of a body are, as it is posed now, in the frame in which its renderer draws what it wears. A clip of the core bends a
 * figure by more joints than the game's model has, and those come first.
 */
final class BodyFrame {
    private static final float UNIT_BLOCKS = 1 / 16F;
    private static final float CHILDS_HEAD_SCALE = 0.75F;
    private static final float CHILDS_HEAD_LOWER_BLOCKS = 1;
    private static final float CHILDS_BODY_SCALE = 0.5F;
    private static final float CHILDS_BODY_LOWER_BLOCKS = 0.75F;
    private static final String BODY = "body";

    private BodyFrame() {}

    /** The model that stands as this body does, while its renderer draws it. */
    @Nullable
    static EntityModel<?> modelOf(LivingEntity body) {
        return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(body) instanceof LivingEntityRenderer<?, ?> renderer
                ? renderer.getModel() : null;
    }

    /** @param head of this model */
    static void toHead(EntityModel<?> model, ModelPart head, PoseStack pose) {
        if (model instanceof HumanoidModel<?> figure) {
            if (isInClip(figure)) {
                PlayerModelBends.translateToAnimHand1(figure, (IPlayerBendModel) figure, HumanoidArm.RIGHT, pose);
            }
            if (figure.young) {
                pose.scale(CHILDS_HEAD_SCALE, CHILDS_HEAD_SCALE, CHILDS_HEAD_SCALE);
                pose.translate(0, CHILDS_HEAD_LOWER_BLOCKS, 0);
            }
        }
        head.translateAndRotate(pose);
    }

    /**
     * To the part {@code body} as the legs carry it: in a clip the chest above it turns and bends without the hips.
     *
     * @return whether this body has such a part, and shows it
     */
    static boolean toHips(EntityModel<?> model, PoseStack pose) {
        if (model instanceof HumanoidModel<?> figure) {
            // Under a disguise a player's own body is hidden and another one drawn in its place.
            boolean isThere = figure.body.visible || figure instanceof PlayerModel<?>;
            if (isThere) {
                toHipsOf(figure, pose);
            }
            return isThere;
        }
        return model instanceof HierarchicalModel<?> being && being.root().hasChild(BODY)
                && toPart(being.root(), being.root().getChild(BODY), pose);
    }

    private static void toHipsOf(HumanoidModel<?> model, PoseStack pose) {
        if (model.young) {
            pose.translate(0, CHILDS_BODY_LOWER_BLOCKS, 0);
            pose.scale(CHILDS_BODY_SCALE, CHILDS_BODY_SCALE, CHILDS_BODY_SCALE);
        }
        if (isInClip(model)) {
            IPlayerBendModel joints = (IPlayerBendModel) model;
            ModelPart whole = joints.jojo_ripples$animMainBody();
            whole.translateAndRotate(pose);
            back(whole, pose);
            ModelPart torso = joints.jojo_ripples$animTorso();
            back(torso, pose);
            torso.translateAndRotate(pose);
        }
        model.body.translateAndRotate(pose);
    }

    /** From where {@code from} hangs down to one of the parts below it. False when that is not to be seen. */
    static boolean toPart(ModelPart from, ModelPart wanted, PoseStack pose) {
        if (!from.visible) {
            return false;
        }
        pose.pushPose();
        from.translateAndRotate(pose);
        if (from == wanted) {
            return true;
        }
        for (ModelPart child : from.children.values()) {
            if (toPart(child, wanted, pose)) {
                return true;
            }
        }
        pose.popPose();
        return false;
    }

    private static boolean isInClip(HumanoidModel<?> model) {
        return model instanceof IHumanoidAnimModel played && played.jojo_rippes$isPlayingAnimation();
    }

    private static void back(ModelPart joint, PoseStack pose) {
        PartPose atRest = joint.getInitialPose();
        pose.translate(-atRest.x * UNIT_BLOCKS, -atRest.y * UNIT_BLOCKS, -atRest.z * UNIT_BLOCKS);
    }
}
