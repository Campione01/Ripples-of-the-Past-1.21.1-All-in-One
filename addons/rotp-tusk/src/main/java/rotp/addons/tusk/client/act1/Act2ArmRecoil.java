package rotp.addons.tusk.client.act1;

import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector3f;
import rotp.addons.tusk.state.TuskState;

/** The third-person recoil of an ACT2-3 nail shot, taken from the first-person clip's arm bone (0.8.0). */
public final class Act2ArmRecoil {
    private static Act1HandModel sample;

    public static void apply(ModelPart arm, HumanoidArm side, TuskState state, float partial) {
        if (state.getShotTicks() <= 0) {
            return;
        }
        if (sample == null) {
            sample = new Act1HandModel(false);
        }
        ModelPart bone = sample.root().getChild("transform").getChild("rform").getChild("right_arm");
        sample.root().getAllParts().forEach(ModelPart::resetPose);
        KeyframeAnimations.animate(sample, Act1Animations.Shooting, 0L, 1.0F, new Vector3f());
        float x = bone.xRot;
        float y = bone.yRot;
        float z = bone.zRot;
        sample.root().getAllParts().forEach(ModelPart::resetPose);
        KeyframeAnimations.animate(sample, Act1Animations.Shoot, (long) ((10 - state.getShotTicks() + partial) * 50.0F),
                1.0F, new Vector3f());
        float mirror = side == HumanoidArm.RIGHT ? 1 : -1;
        arm.xRot += bone.xRot - x;
        arm.yRot += (bone.yRot - y) * mirror;
        arm.zRot += (bone.zRot - z) * mirror;
    }

    private Act2ArmRecoil() {}
}
