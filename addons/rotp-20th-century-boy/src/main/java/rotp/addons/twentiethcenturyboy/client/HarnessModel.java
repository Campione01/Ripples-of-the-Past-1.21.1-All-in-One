package rotp.addons.twentiethcenturyboy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.firstperson.FirstPersonModelLayer;

/** A rigid plate rig. Its hinges follow the actual player joints, including the core's knee and elbow bends. */
final class HarnessModel extends Model {
    private final ModelPart body;
    private final ModelPart torso;
    private final ModelPart waist;
    private final ModelPart upper;
    private final ModelPart lower;
    private final ModelPart head;
    private final ModelPart leftAntenna;
    private final ModelPart rightAntenna;
    private final ModelPart leftDrum;
    private final ModelPart rightDrum;
    private final Limb leftArm;
    private final Limb rightArm;
    private final Limb leftLeg;
    private final Limb rightLeg;

    HarnessModel(LayerDefinition definition) {
        super(RenderType::entityTranslucentCull);
        body = definition.bakeRoot().getChild("body");
        torso = body.getChild("torso");
        waist = torso.getChild("torso_bend");
        upper = waist.getChild("torso_no_arms");
        lower = torso.getChild("torso_lower");
        head = waist.getChild("head");
        leftAntenna = head.getChild("antenna_left");
        rightAntenna = head.getChild("antenna_right");
        leftDrum = upper.getChild("left_drum");
        rightDrum = upper.getChild("right_drum");
        leftArm = Limb.of(waist, "left_arm");
        rightArm = Limb.of(waist, "right_arm");
        leftLeg = Limb.of(body, "left_leg");
        rightLeg = Limb.of(body, "right_leg");
    }

    void pose(HumanoidModel<?> parent, boolean narrow, boolean armored, boolean helmet,
            boolean leggings, boolean boots, float lock, float impact) {
        IPlayerBendModel bends = animated(parent);
        body.resetPose();
        torso.resetPose();
        waist.resetPose();
        PartPose hips = body.getInitialPose();
        ModelPart chest = waist;
        if (bends != null) {
            ModelPart base = bends.jojo_ripples$animMainBody();
            ModelPart trunk = bends.jojo_ripples$animTorso();
            chest = bends.jojo_ripples$animTorsoBend();
            hips = base.getInitialPose();
            // Express PlayerModelBends.renderWithBends in the skin's nested local frames.
            body.copyFrom(base);
            torso.copyFrom(trunk);
            PartPose rest = trunk.getInitialPose();
            torso.setPos(trunk.x - hips.x - rest.x, trunk.y - hips.y - rest.y, trunk.z - hips.z - rest.z);
            waist.copyFrom(chest);
            rest = chest.getInitialPose();
            waist.setPos(2 * chest.x - rest.x, 2 * chest.y - rest.y, 2 * chest.z - rest.z);
        }

        leftLeg.follow(parent.leftLeg, bends == null ? null : bends.jojo_ripples$animLeftLegBend());
        rightLeg.follow(parent.rightLeg, bends == null ? null : bends.jojo_ripples$animRightLegBend());
        relativeTo(leftLeg.root, hips.x, hips.y, hips.z);
        relativeTo(rightLeg.root, hips.x, hips.y, hips.z);
        lower.copyFrom(parent.body);
        lower.visible = parent.body.visible;
        upper.copyFrom(parent.body);
        upper.visible = parent.body.visible;
        head.copyFrom(parent.head);
        head.visible = parent.head.visible;
        // Fit the armor layers after copying the current pose, without shifting the hinge positions.
        if (armored) {
            upper.zScale *= 1.42F;
            lower.zScale *= 1.42F;
            lower.xScale *= 1.21F;
        }
        if (helmet) {
            head.xScale *= 1.16F;
            head.zScale *= 1.16F;
            head.yScale *= 1.08F;
        }
        leftLeg.fitLeg(leggings, boots);
        rightLeg.fitLeg(leggings, boots);
        poseArm(parent, bends, HumanoidArm.LEFT, narrow, armored);
        poseArm(parent, bends, HumanoidArm.RIGHT, narrow, armored);
        relativeTo(upper, chest.x, chest.y, chest.z);
        relativeTo(head, chest.x, chest.y, chest.z);
        relativeTo(leftArm.root, chest.x, chest.y, chest.z);
        relativeTo(rightArm.root, chest.x, chest.y, chest.z);

        float sweep = lock * 0.06F + impact * 0.045F;
        leftAntenna.xRot = leftAntenna.getInitialPose().xRot - sweep;
        rightAntenna.xRot = rightAntenna.getInitialPose().xRot - sweep;
        float compression = 0.24F * lock + 0.2F * impact * impact;
        leftDrum.y = leftDrum.getInitialPose().y + compression;
        rightDrum.y = rightDrum.getInitialPose().y + compression;
    }

    private static IPlayerBendModel animated(HumanoidModel<?> model) {
        return FirstPersonModelLayer.isRipplesAnimPlaying(model)
                && model instanceof IPlayerBendModel bends ? bends : null;
    }

    private static void relativeTo(ModelPart part, float x, float y, float z) {
        part.setPos(part.x - x, part.y - y, part.z - z);
    }

    private ModelPart poseArm(HumanoidModel<?> parent, IPlayerBendModel bends,
            HumanoidArm side, boolean narrow, boolean armored) {
        boolean left = side == HumanoidArm.LEFT;
        Limb arm = left ? leftArm : rightArm;
        ModelPart elbow = bends == null ? null
                : left ? bends.jojo_ripples$animLeftArmBend() : bends.jojo_ripples$animRightArmBend();
        arm.follow(left ? parent.leftArm : parent.rightArm, elbow);
        float width = narrow ? 3.5F : armored ? 6.5F : 4.5F;
        float scale = width / 4.5F;
        arm.root.x += (left ? 1 : -1) * ((narrow ? 0.5F : 1.0F) - scale);
        arm.root.xScale *= scale;
        if (armored) {
            arm.root.zScale *= scale;
        }
        return arm.root;
    }

    void renderHand(HumanoidModel<?> parent, HumanoidArm side, boolean narrow, boolean armored, PoseStack stack,
            VertexConsumer vertices, int light, int overlay, int color) {
        // The core has already posed this arm in first-person space, without the trunk transform.
        ModelPart arm = poseArm(parent, animated(parent), side, narrow, armored);
        arm.render(stack, vertices, light, overlay, color);
    }

    @Override
    public void renderToBuffer(PoseStack stack, VertexConsumer vertices, int light, int overlay, int color) {
        stack.pushPose();
        try {
            body.translateAndRotate(stack);
            leftLeg.root.render(stack, vertices, light, overlay, color);
            rightLeg.root.render(stack, vertices, light, overlay, color);
            torso.translateAndRotate(stack);
            lower.render(stack, vertices, light, overlay, color);
            waist.translateAndRotate(stack);
            upper.render(stack, vertices, light, overlay, color);
            head.render(stack, vertices, light, overlay, color);
            leftArm.root.render(stack, vertices, light, overlay, color);
            rightArm.root.render(stack, vertices, light, overlay, color);
        }
        finally {
            stack.popPose();
        }
    }

    private record Limb(ModelPart root, ModelPart bend) {
        static Limb of(ModelPart parent, String name) {
            ModelPart root = parent.getChild(name);
            return new Limb(root, root.getChild(name + "_bend"));
        }

        void fitLeg(boolean leggings, boolean boots) {
            float upper = leggings ? 5.5F / 4.5F : 1;
            float lower = boots ? 6.5F / 4.5F : upper;
            root.xScale *= upper;
            root.zScale *= upper;
            bend.xScale *= lower / upper;
            bend.zScale *= lower / upper;
        }

        void follow(ModelPart source, ModelPart hinge) {
            root.copyFrom(source);
            root.visible = source.visible;
            if (hinge == null) {
                bend.resetPose();
            }
            else {
                bend.copyFrom(hinge);
            }
        }
    }
}
