package rotp.core.api.client.render;

import org.joml.Quaternionf;

import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The way to a part of a body for what a render layer hangs on it. A clip of the core moves a body by joints the game's model
 * does not have, so the pose of a part alone leaves out how the trunk turned, dropped and bent.
 *
 * <p>Every method changes the pose stack only, and does nothing to a body that plays no clip. For the render thread, inside a
 * render layer, where the wearer's model is posed for this frame. A whole model worn on the body takes {@link WornPose}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class BodyJoints {
	private BodyJoints() {}

	/** From the layer's space to the one the head, the body part and the arms are posed in: call it before the part's own pose. */
	public static void toChest(HumanoidModel<?> wearer, PoseStack poseStack) {
		if (isInClip(wearer)) {
			PlayerModelBends.repositionCloak(wearer, (IPlayerBendModel) wearer, poseStack);
		}
	}

	/** From the layer's space to the one the legs are posed in: call it before the leg's own pose. */
	public static void toHips(HumanoidModel<?> wearer, PoseStack poseStack) {
		if (isInClip(wearer)) {
			ModelPart hips = ((IPlayerBendModel) wearer).jojo_ripples$animMainBody();
			hips.translateAndRotate(poseStack);
			poseStack.translate(-hips.getInitialPose().x / 16, -hips.getInitialPose().y / 16, -hips.getInitialPose().z / 16);
		}
	}

	/** From the space of the body part to its half below the waist, for what hangs lower than 6 pixels: call it after the part's own pose. */
	public static void belowWaist(HumanoidModel<?> wearer, PoseStack poseStack) {
		if (isInClip(wearer)) {
			// the lower half is drawn bent back against the chest
			below(((IPlayerBendModel) wearer).jojo_ripples$animTorsoBend(), -1, poseStack);
		}
	}

	/** From the space of an arm to its half below the elbow, for what sits lower than 4 pixels: call it after the arm's own pose. */
	public static void belowElbow(HumanoidModel<?> wearer, HumanoidArm side, PoseStack poseStack) {
		if (isInClip(wearer)) {
			IPlayerBendModel joints = (IPlayerBendModel) wearer;
			below(side == HumanoidArm.LEFT ? joints.jojo_ripples$animLeftArmBend() : joints.jojo_ripples$animRightArmBend(), 1, poseStack);
		}
	}

	/** From the space of a leg to its half below the knee, for what sits lower than 6 pixels: call it after the leg's own pose. */
	public static void belowKnee(HumanoidModel<?> wearer, HumanoidArm side, PoseStack poseStack) {
		if (isInClip(wearer)) {
			IPlayerBendModel joints = (IPlayerBendModel) wearer;
			below(side == HumanoidArm.LEFT ? joints.jojo_ripples$animLeftLegBend() : joints.jojo_ripples$animRightLegBend(), 1, poseStack);
		}
	}

	/** As {@link PlayerModelBends#drawBentCubes} poses the lower half of a part. */
	private static void below(ModelPart joint, int bendSign, PoseStack poseStack) {
		poseStack.translate(joint.x / 16, joint.y / 16, joint.z / 16);
		poseStack.mulPose(new Quaternionf().rotationZYX(joint.zRot, joint.yRot, bendSign * joint.xRot));
		poseStack.translate(0, -joint.getInitialPose().y / 16, 0);
	}

	/** Whether a clip of the core poses this body now. */
	public static boolean isInClip(HumanoidModel<?> wearer) {
		return FirstPersonModelLayer.isRipplesAnimPlaying(wearer);
	}
}
