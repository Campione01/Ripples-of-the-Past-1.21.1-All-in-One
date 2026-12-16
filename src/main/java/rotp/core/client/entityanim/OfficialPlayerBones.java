package rotp.core.client.entityanim;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The bones of the official in-game player rig ({@code geo_rotp/player_anim.geo.json}, on which the official mod draws
 * every pose) that our player model has no part for, and how a clip keyed on them is read: a bone between two of ours
 * is folded into the one we keep, as the rig would have stacked their transforms, and two item bones only differ in
 * name. The other bones are the same as ours: body, torso, torso_bend, head, left_arm, right_arm, left_leg, right_leg,
 * their _bend bones, cape and cape_bend; but the rig turns torso at the hips, with waist inside it, where our torso
 * turns at the neck ({@link #torsoAtNeck}). The official user template {@code gecko player anim.bbmodel} turns torso at
 * the neck and has no waist, so a torso turn made on it shows here as the official mod shows it, at the hips. Bones of
 * the official rig that are none of these (neck, torso_no_arms, torso_lower, the shoulders, hips) move nothing here.
 * <p>
 * No client classes, so game tests can check the fold on the server.
 */
public final class OfficialPlayerBones {
	private OfficialPlayerBones() {}

	public static final String TORSO = "torso";
	public static final String WAIST = "waist";
	// the official rig's torso and waist pivots (Blockbench y 12 and 15) from our torso's (y 24), model part units, y down
	private static final Vector3f HIPS_FROM_NECK = new Vector3f(0, 12, 0);
	private static final Vector3f WAIST_FROM_NECK = new Vector3f(0, 9, 0);

	/**
	 * {@code outer} is the parent bone and {@code inner} its child in the official rig; {@code kept} is the one of them
	 * our model has. {@code innerPivotFromOuter}: the child's pivot less the parent's, in model part units (y down).
	 */
	public record Fold(String outer, String inner, String kept, Vector3f innerPivotFromOuter) {}

	public static final List<Fold> FOLDS = List.of(
			// body_rot, pivot (0, 24, 0) in Blockbench (y up from the feet), turns the whole body about the top of the torso;
			// body's pivot is (0, 12, 0)
			new Fold("body_rot", "body", "body", new Vector3f(0, 12, 0)),
			new Fold("head", "head_rot", "head", new Vector3f()),
			new Fold("left_arm_xrot", "left_arm", "left_arm", new Vector3f()),
			new Fold("right_arm_xrot", "right_arm", "right_arm", new Vector3f()),
			new Fold("left_leg_xrot", "left_leg", "left_leg", new Vector3f()),
			new Fold("right_leg_xrot", "right_leg", "right_leg", new Vector3f()));

	public static final Map<String, String> RENAMED = Map.of(
			"left_item", "leftItem",
			"right_item", "rightItem");

	public static boolean isOfficialOnly(String bone) {
		if (RENAMED.containsKey(bone) || WAIST.equals(bone)) {
			return true;
		}
		for (Fold fold : FOLDS) {
			if (fold.outer.equals(bone) && !fold.kept.equals(bone) || fold.inner.equals(bone) && !fold.kept.equals(bone)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a clip keying these bones draws differently on our model than on the official rig unless it is remapped. */
	public static boolean remaps(Collection<String> bones) {
		for (String bone : bones) {
			if (TORSO.equals(bone) || isOfficialOnly(bone)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Our torso, turning at the neck, doing what the official torso (turning at the hips H) and the waist inside it (at W)
	 * did together: translate(H + tT) R_T translate(W - H + tW) R_W translate(-W) is one part at the neck with
	 * R = R_T R_W and position offset H + tT + R_T (W + tW - H - R_W W). Same units as {@link #fold}.
	 */
	public static void torsoAtNeck(Vector3f torsoRot, Vector3f torsoPos, Vector3f waistRot, Vector3f waistPos,
			Vector3f destRot, Vector3f destPos) {
		Quaternionf torso = new Quaternionf().rotationZYX(torsoRot.z, torsoRot.y, torsoRot.x);
		Quaternionf waist = new Quaternionf().rotationZYX(waistRot.z, waistRot.y, waistRot.x);
		Vector3f waistAtRest = waist.transform(new Vector3f(WAIST_FROM_NECK));
		Vector3f pos = new Vector3f(WAIST_FROM_NECK).add(waistPos).sub(HIPS_FROM_NECK).sub(waistAtRest);
		torso.transform(pos);
		pos.add(HIPS_FROM_NECK).add(torsoPos);
		torso.mul(waist).conjugate().getEulerAnglesXYZ(destRot);
		destRot.negate();
		destPos.set(pos);
	}

	/**
	 * One part that does what a parent part and its child did together. A part draws as translate(position), then
	 * rotate(Z, Y, X), so parent then child is translate(tP) R_P translate(c + tC) R_C, where c is the child's pivot
	 * from the parent's: one part with the child's pivot does the same with R = R_P R_C and position offset
	 * tP + R_P (c + tC) - c. Rotations are model part angles in radians, positions offsets in model part units.
	 */
	public static void fold(Vector3f outerRot, Vector3f outerPos, Vector3f innerRot, Vector3f innerPos,
			Vector3f innerPivotFromOuter, Vector3f destRot, Vector3f destPos) {
		Quaternionf outer = new Quaternionf().rotationZYX(outerRot.z, outerRot.y, outerRot.x);
		Quaternionf inner = new Quaternionf().rotationZYX(innerRot.z, innerRot.y, innerRot.x);
		Vector3f pos = new Vector3f(innerPivotFromOuter).add(innerPos);
		outer.transform(pos);
		pos.add(outerPos).sub(innerPivotFromOuter);
		// JOML 1.10.5's getEulerAnglesZYX does not invert rotationZYX; Rz Ry Rx inverted is Rx Ry Rz of the negated angles
		outer.mul(inner).conjugate().getEulerAnglesXYZ(destRot);
		destRot.negate();
		destPos.set(pos);
	}
}
