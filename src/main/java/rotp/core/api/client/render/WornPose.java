package rotp.core.api.client.render;

import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.compat.v1_21_4.OldPlayerModelJank;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The pose of what a body wears: a suit, gloves, a glow round it, another body drawn in its place.
 *
 * <p>The core lays its clips on the wearer's model after {@code setupAnim}. A worn model that calls {@code setupAnim} in its
 * render layer stands in vanilla's pose again and comes apart from the wearer, so it copies the pose here instead. For the
 * render thread, inside a render layer, where the wearer's model is posed for this frame.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class WornPose {
	private WornPose() {}

	/**
	 * Lays the worn model on the body as it is drawn, limb on limb. Visibility is left alone.
	 *
	 * @param wearer the posed model of the body, whose parts may be hidden
	 * @param worn the model to pose
	 */
	public static void copy(HumanoidModel<?> wearer, HumanoidModel<?> worn) {
		copyProperties(wearer, worn);
		OldPlayerModelJank._onAnimate(worn);
	}

	/**
	 * {@link #copy} for a whole body drawn in the wearer's place, which keeps shoulders and elbows of its own: a clip moves an
	 * arm from where its own model has it, and slim arms hang half a pixel lower than wide ones.
	 *
	 * @param entity the wearer
	 * @param wearer the posed model of the wearer, whose parts may be hidden
	 * @param body the model to pose
	 */
	public static void copyToBody(LivingEntity entity, HumanoidModel<?> wearer, HumanoidModel<?> body) {
		copyProperties(wearer, body);
		AnimFramePose clip = ((AnimatedEntity) entity).jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL);
		IPlayerBendModel from = (IPlayerBendModel) wearer;
		IPlayerBendModel to = (IPlayerBendModel) body;
		body.leftArm.y += clipShare(clip, "left_arm") * restHeightApart(wearer.leftArm, body.leftArm);
		body.rightArm.y += clipShare(clip, "right_arm") * restHeightApart(wearer.rightArm, body.rightArm);
		to.jojo_ripples$animLeftArmBend().y += restHeightApart(from.jojo_ripples$animLeftArmBend(), to.jojo_ripples$animLeftArmBend());
		to.jojo_ripples$animRightArmBend().y += restHeightApart(from.jojo_ripples$animRightArmBend(), to.jojo_ripples$animRightArmBend());
		OldPlayerModelJank._onAnimate(body);
	}

	/** How far the clip decides where the arm is; vanilla puts arms of both shapes at one height. */
	private static float clipShare(AnimFramePose clip, String arm) {
		return clip == null || clip.getIfPresent(arm) == null ? 0 : Mth.clamp(clip.blendWeight, 0, 1);
	}

	private static float restHeightApart(ModelPart from, ModelPart to) {
		return to.getInitialPose().y - from.getInitialPose().y;
	}

	/** Both are models of the entity being drawn, whatever their type arguments say. */
	@SuppressWarnings("unchecked")
	private static void copyProperties(HumanoidModel<?> from, HumanoidModel<?> to) {
		((HumanoidModel<LivingEntity>) from).copyPropertiesTo((HumanoidModel<LivingEntity>) to);
	}
}
