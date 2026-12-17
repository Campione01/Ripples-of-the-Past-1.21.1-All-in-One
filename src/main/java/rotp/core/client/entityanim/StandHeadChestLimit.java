package rotp.core.client.entityanim;

import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.util.functions.MathUtil;

/**
 * A skin's "head_chest_limit": a clip that already twists the head away from the chest (head.y) leaves little room for the
 * look, so the head's turn against the chest, head.y + head_rot.y, stops at the limit and the rest turns the body instead.
 * The head keeps pointing where it would have; only the share that would twist the neck past the limit moves to body_rot.
 */
public final class StandHeadChestLimit {
	public static final String HEAD = "head";
	public static final String HEAD_LOOK = "head_rot";
	public static final String BODY_TURN = "body_rot";

	private StandHeadChestLimit() {}

	/** Pose offsets are radians; the limit is degrees on each side. Returns whether the pose changed. */
	public static boolean apply(AnimFramePose pose, float limitDegrees) {
		ModelPartFrame look = pose.getIfPresent(HEAD_LOOK);
		if (look == null) {
			return false;
		}
		ModelPartFrame head = pose.getIfPresent(HEAD);
		float turn = look.rotationOffset.y + (head != null ? head.rotationOffset.y : 0);
		float max = Math.abs(limitDegrees) * MathUtil.DEG_TO_RAD;
		float excess = turn > max ? turn - max : turn < -max ? turn + max : 0;
		if (excess == 0) {
			return false;
		}
		look.rotationOffset.y -= excess;
		pose.getForModelPart(BODY_TURN).rotationOffset.y += excess;
		return true;
	}
}
