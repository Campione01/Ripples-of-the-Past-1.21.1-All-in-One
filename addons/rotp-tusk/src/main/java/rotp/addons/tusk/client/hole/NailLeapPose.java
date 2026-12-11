package rotp.addons.tusk.client.hole;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** The ACT1 nail leap's body pose (0.8.0 NailLeapPose). */
public final class NailLeapPose {
    public static void apply(PlayerModel<?> m, float ticks) {
        float p = Mth.clamp(ticks / 6.666F, 0.0F, 1.0F);
        float kick = (float) Math.sin(Math.PI * Math.min(1.0F, p / 0.25F));
        float settle = (float) Mth.smoothstep(Mth.clamp((p - 0.25F) / 0.75F, 0.0F, 1.0F));
        float arm = Mth.lerp(settle, -1.8F, -0.45F) - kick * 0.25F;
        m.head.resetPose();
        m.body.resetPose();
        m.rightArm.resetPose();
        m.leftArm.resetPose();
        m.rightLeg.resetPose();
        m.leftLeg.resetPose();
        m.rightArm.xRot = m.leftArm.xRot = arm;
        m.rightArm.yRot = -0.12F;
        m.leftArm.yRot = 0.12F;
        m.rightArm.zRot = -0.25F;
        m.leftArm.zRot = 0.25F;
        m.head.xRot = -0.12F * (1.0F - settle);
        copy(m.hat, m.head);
        copy(m.jacket, m.body);
        copy(m.rightSleeve, m.rightArm);
        copy(m.leftSleeve, m.leftArm);
        copy(m.rightPants, m.rightLeg);
        copy(m.leftPants, m.leftLeg);
    }

    private static void copy(ModelPart to, ModelPart from) {
        to.copyFrom(from);
        to.xScale = from.xScale;
        to.yScale = from.yScale;
        to.zScale = from.zScale;
    }

    private NailLeapPose() {}
}
