package rotp.addons.badcompany.client;

import org.joml.Matrix3f;
import org.joml.Vector3f;

import rotp.addons.badcompany.entity.BadCompanySoldierEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

public final class BadCompanySoldierModel
        extends PlayerModel<BadCompanySoldierEntity> {
    private static final float TORSO_YAW = 0.9599311F;
    private static final float SHOULDER_X = 5.0F * (float) Math.cos(TORSO_YAW);
    private static final float SHOULDER_Z = 5.0F * (float) Math.sin(TORSO_YAW);
    private static final Vector3f SHOOTING_ARM = new Matrix3f().rotationY(TORSO_YAW)
            .rotateZYX(-0.10000736F, -0.51487213F, -1.3699089F).getEulerAnglesZYX(new Vector3f());

    public BadCompanySoldierModel(ModelPart root) {
        super(root, false);
    }

    @Override
    public void setupAnim(
            BadCompanySoldierEntity entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        super.setupAnim(
                entity,
                limbSwing,
                limbSwingAmount,
                ageInTicks,
                netHeadYaw,
                headPitch);
        applyPose(entity.isShooting(), entity.isParachuting(), entity.isClimbing(), (float) entity.getY());
    }

    void applyPose(boolean shooting, boolean parachuting, boolean climbing, float height) {
        if (parachuting) {
            if (shooting) {
                rightArm.setRotation(-1.4398966F, 0.0F, 0.0F);
            }
            else {
                rightArm.setRotation(-2.8838127F, 0.026211355F, -0.3043418F);
            }
            leftArm.setRotation(-2.7992027F, 0.07907214F, 0.4377949F);
        }
        else if (shooting) {
            // In 1.16 the head and arms were children of the torso. PlayerModel uses siblings,
            // so compose the shoulder pivots and rotations here. The head counter-turn cancels the twist.
            body.yRot = TORSO_YAW;
            head.yRot = 0.0F;
            rightArm.setPos(-SHOULDER_X, 2.0F, SHOULDER_Z);
            leftArm.setPos(SHOULDER_X, 2.0F, -SHOULDER_Z);
            rightArm.setRotation(SHOOTING_ARM.x, SHOOTING_ARM.y, SHOOTING_ARM.z);
            leftArm.setRotation(-1.5271631F, TORSO_YAW, 0.0F);
            jacket.copyFrom(body);
            hat.copyFrom(head);
        }
        else if (climbing) {
            float offset = 0.7853982F * Mth.cos(height * 2.0F);
            rightArm.setRotation(-2.5743606F + offset, 0.0F, 0.0F);
            leftArm.setRotation(-2.5743606F - offset, 0.0F, 0.0F);
        }
        else {
            return;
        }
        rightSleeve.copyFrom(rightArm);
        leftSleeve.copyFrom(leftArm);
    }
}
