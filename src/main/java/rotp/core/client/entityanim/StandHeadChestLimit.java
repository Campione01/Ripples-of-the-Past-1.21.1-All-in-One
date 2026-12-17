package rotp.core.client.entityanim;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.util.functions.MathUtil;

import net.minecraft.client.model.geom.ModelPart;

/**
 * A skin's "head_chest_limit": a clip that already twists the head away from the chest (head.y) leaves little room for the
 * look, so the head's turn against the chest, head.y + head_rot.y, stops at the limit and the rest turns the body instead.
 * The head keeps pointing where it would have; only the share that would twist the neck past the limit moves to body_rot.
 * Every way a Stand's pose is made (native clip, an add-on's clip, no clip at all) goes through here.
 */
public final class StandHeadChestLimit {
	public static final String HEAD = "head";
	public static final String HEAD_LOOK = "head_rot";
	public static final String BODY_TURN = "body_rot";

	private StandHeadChestLimit() {}

	/** What a turn (radians) is past the limit (degrees) on either side, signed; 0 inside it. */
	static float excess(float turn, float limitDegrees) {
		float max = Math.abs(limitDegrees) * MathUtil.DEG_TO_RAD;
		return turn > max ? turn - max : turn < -max ? turn + max : 0;
	}

	/** Pose offsets are radians; the limit is degrees on each side. Returns whether the pose changed. */
	public static boolean apply(AnimFramePose pose, float limitDegrees) {
		ModelPartFrame look = pose.getIfPresent(HEAD_LOOK);
		if (look == null) {
			return false;
		}
		ModelPartFrame head = pose.getIfPresent(HEAD);
		float excess = excess(look.rotationOffset.y + (head != null ? head.rotationOffset.y : 0), limitDegrees);
		if (excess == 0) {
			return false;
		}
		look.rotationOffset.y -= excess;
		pose.getForModelPart(BODY_TURN).rotationOffset.y += excess;
		return true;
	}

	/** The pose of a Stand whose skin states a limit, or inherits one; any other is left as it is. */
	public static void applyIfLimited(AnimFramePose pose, @Nullable Float limitDegrees) {
		if (limitDegrees != null) {
			apply(pose, limitDegrees.floatValue());
		}
	}

	/**
	 * A Stand with no clip turns its head part alone, to the look. Its body turns for the rest when the model has a body_rot
	 * part; a model without one keeps its head as it was.
	 */
	public static boolean applyToParts(ModelPart head, @Nullable ModelPart bodyTurn, float limitDegrees) {
		float excess = excess(head.yRot, limitDegrees);
		if (excess == 0 || bodyTurn == null) {
			return false;
		}
		head.yRot -= excess;
		bodyTurn.yRot += excess;
		return true;
	}
}
