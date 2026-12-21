package rotp.core.client.entityanim.pose;

import java.util.Map;

import org.joml.Vector3f;

import rotp.core.client.entityanim.OfficialPlayerBones;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;

/** A player pose keyed on the official rig's bones, put onto ours (OfficialPlayerBones). */
public final class OfficialRigPose {
	private static final String[] TRUNK = { "body_rot", "body", OfficialPlayerBones.TORSO, OfficialPlayerBones.WAIST };

	private OfficialRigPose() {}

	public static void remap(AnimFramePose pose) {
		pose.jojoPoseLeanXRot = 0;
		for (String bone : TRUNK) {
			ModelPartFrame frame = pose.getIfPresent(bone);
			if (frame != null) pose.jojoPoseLeanXRot += frame.rotationOffset.x;
		}
		if (pose.pose.isEmpty() || !OfficialPlayerBones.remaps(pose.pose.keySet())) {
			return;
		}
		for (Map.Entry<String, String> renamed : OfficialPlayerBones.RENAMED.entrySet()) {
			ModelPartFrame official = pose.pose.remove(renamed.getKey());
			if (official != null) {
				official.copyTo(pose.getForModelPart(renamed.getValue()));
				// the pose keeps its removed frames for reuse, and a clip may key only some channels of one
				official.clear();
			}
		}
		for (OfficialPlayerBones.Fold fold : OfficialPlayerBones.FOLDS) {
			String gone = fold.kept().equals(fold.outer()) ? fold.inner() : fold.outer();
			ModelPartFrame goneFrame = pose.pose.remove(gone);
			if (goneFrame == null) {
				continue;
			}
			ModelPartFrame kept = pose.getForModelPart(fold.kept());
			ModelPartFrame outer = gone.equals(fold.outer()) ? goneFrame : kept;
			ModelPartFrame inner = gone.equals(fold.inner()) ? goneFrame : kept;
			Vector3f rot = new Vector3f();
			Vector3f pos = new Vector3f();
			OfficialPlayerBones.fold(outer.rotationOffset, outer.positionOffset, inner.rotationOffset, inner.positionOffset,
					fold.innerPivotFromOuter(), rot, pos);
			kept.rotationOffset.set(rot);
			kept.positionOffset.set(pos);
			goneFrame.clear();
		}
		ModelPartFrame waist = pose.pose.remove(OfficialPlayerBones.WAIST);
		if (waist != null || pose.pose.containsKey(OfficialPlayerBones.TORSO)) {
			ModelPartFrame torso = pose.getForModelPart(OfficialPlayerBones.TORSO);
			Vector3f rot = new Vector3f();
			Vector3f pos = new Vector3f();
			OfficialPlayerBones.torsoAtNeck(torso.rotationOffset, torso.positionOffset,
					waist != null ? waist.rotationOffset : new Vector3f(), waist != null ? waist.positionOffset : new Vector3f(),
					rot, pos);
			torso.rotationOffset.set(rot);
			torso.positionOffset.set(pos);
			if (waist != null) waist.clear();
		}
	}
}
