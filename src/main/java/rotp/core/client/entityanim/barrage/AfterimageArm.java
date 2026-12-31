package rotp.core.client.entityanim.barrage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.animelement.AnimationChannelQuery;
import rotp.core.client.entityanim.molang.animelement.IAnimationChannel;
import rotp.core.client.entityanim.molang.animelement.KeyframeQuery;
import rotp.core.client.entityrender.stand.ArmsModePlace;
import rotp.core.client.entityrender.stand.GuardInView;
import rotp.core.compat.v1_21_4.missingmethods._PartPose;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;

/**
 * One arm of a Stand's rig as its afterimages draw it, built once per model. The bones from the root to the arm are walked
 * for their transform and never drawn, so a rig with cubes on the way (a torso bone above the shoulder) sends no copy of
 * them into the air; what the arm carries, shoulder plates and spikes included, is drawn as the frame left it shown. A
 * pose touches only these bones, however many the rig has.
 */
public final class AfterimageArm {
	private static final Vector3f SCRATCH = new Vector3f();

	private final ModelPart arm;
	private final ModelPart[] toArm;
	private final ModelPart[] parts;
	private final String[] names;
	private final boolean[] hidden;
	private final Map<RotpAnimDefinition, ClipChannels> clips = new IdentityHashMap<>();
	private final Quaternionf parentRotation = new Quaternionf();
	private final Quaternionf localPitch = new Quaternionf();
	private final Quaternionf partRotation = new Quaternionf();
	/** The arm's joint in the model with every bone at rest, in pixels. */
	private final Vector3f restJoint;
	/** And where {@link #moveToPlace} has set it. */
	private final Vector3f joint = new Vector3f();
	@Nullable private ArmsModePlace place;

	private AfterimageArm(ModelPart arm, List<ModelPart> toArm, List<ModelPart> parts, List<String> names,
			@Nullable Collection<ModelPart> initiallyHidden) {
		this.arm = arm;
		this.toArm = toArm.toArray(ModelPart[]::new);
		this.parts = parts.toArray(ModelPart[]::new);
		this.names = names.toArray(String[]::new);
		this.restJoint = restJoint(this.toArm, arm);
		this.hidden = new boolean[this.parts.length];
		for (int i = 0; i < this.parts.length; i++) {
			hidden[i] = initiallyHidden != null && initiallyHidden.contains(this.parts[i]);
		}
	}

	/** Null when the arm is not under the root. */
	@Nullable
	public static AfterimageArm of(ModelPart root, ModelPart arm, @Nullable Collection<ModelPart> initiallyHidden) {
		List<ModelPart> toArm = new ArrayList<>();
		List<String> names = new ArrayList<>();
		if (!findPath(root, "", arm, toArm, names)) {
			return null;
		}
		List<ModelPart> parts = new ArrayList<>(toArm);
		for (Map.Entry<String, ModelPart> child : toArm.get(toArm.size() - 1).children.entrySet()) {
			if (child.getValue() == arm) {
				addTree(arm, child.getKey(), parts, names);
				break;
			}
		}
		return new AfterimageArm(arm, toArm, parts, names, initiallyHidden);
	}

	// root first, the arm's parent last
	private static boolean findPath(ModelPart from, String fromName, ModelPart target, List<ModelPart> path, List<String> names) {
		path.add(from);
		names.add(fromName);
		for (Map.Entry<String, ModelPart> child : from.children.entrySet()) {
			if (child.getValue() == target || findPath(child.getValue(), child.getKey(), target, path, names)) {
				return true;
			}
		}
		path.remove(path.size() - 1);
		names.remove(names.size() - 1);
		return false;
	}

	private static void addTree(ModelPart part, String name, List<ModelPart> parts, List<String> names) {
		parts.add(part);
		names.add(name);
		for (Map.Entry<String, ModelPart> child : part.children.entrySet()) {
			addTree(child.getValue(), child.getKey(), parts, names);
		}
	}

	public ModelPart arm() {
		return arm;
	}

	/** Where the arms of the arms' mode have their joints from now on, for the arm itself and its afterimages; null for in the body. */
	public void setPlace(@Nullable ArmsModePlace place) {
		this.place = place;
	}

	/**
	 * Moves the posed arm to its {@link #setPlace place}, its joint there whatever the bones above it do, and turns it as
	 * the place says. Nothing without a place. Once after each pose.
	 */
	public void moveToPlace() {
		if (place == null) return;
		place.joint(restJoint, joint);
		moveAndTurn(joint, place.aim(joint, localPitch));
	}

	/** The joint to this point of the model, in pixels, and the arm turned about it in the model's axes. */
	private void moveAndTurn(Vector3f to, Quaternionf turn) {
		Vector3f inParent = SCRATCH.set(to);
		Quaternionf parent = parentRotation.identity();
		for (ModelPart part : toArm) {
			inParent.sub(part.x, part.y, part.z);
			partRotation.rotationZYX(part.zRot, part.yRot, part.xRot);
			partRotation.transformInverse(inParent);
			inParent.div(part.xScale, part.yScale, part.zScale);
			parent.mul(partRotation);
		}
		arm.setPos(inParent.x, inParent.y, inParent.z);
		// as in alignBarragePitch: P * (P^-1 * turn * P) = turn * P, and ZYX angles by the inverted XYZ
		partRotation.set(parent).conjugate().mul(turn).mul(parent)
				.rotateZYX(arm.zRot, arm.yRot, arm.xRot).conjugate().getEulerAnglesXYZ(SCRATCH);
		arm.setRotation(-SCRATCH.x, -SCRATCH.y, -SCRATCH.z);
	}

	/** What is drawn of the arm at its place, in the model. */
	public GuardInView.Arm drawn() {
		PoseStack pose = new PoseStack();
		enter(pose);
		List<Vector3f[]> boxes = new ArrayList<>();
		Forearm forearm = new Forearm();
		collectBoxes(arm, false, pose, boxes, forearm);
		return new GuardInView.Arm(new Vector3f(joint), forearm.box, boxes);
	}

	private static final class Forearm {
		boolean onItsBone;
		float volume;
		@Nullable Vector3f[] box;
	}

	private void collectBoxes(ModelPart part, boolean isForearm, PoseStack poseStack, List<Vector3f[]> boxes, Forearm forearm) {
		if (!part.visible) return;
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		Matrix4f pose = poseStack.last().pose();
		for (ModelPart.Cube cube : part.cubes) {
			Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
			Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
			for (ModelPart.Polygon face : cube.polygons) {
				for (ModelPart.Vertex vertex : face.vertices) {
					min.min(vertex.pos);
					max.max(vertex.pos);
				}
			}
			if (min.x > max.x) continue;
			Vector3f[] box = new Vector3f[8];
			for (int i = 0; i < box.length; i++) {
				Vector3f corner = new Vector3f((i & 1) == 0 ? min.x : max.x, (i & 2) == 0 ? min.y : max.y, (i & 4) == 0 ? min.z : max.z);
				box[i] = pose.transformPosition(corner.div(16)).mul(16);
			}
			boxes.add(box);
			// the largest box of the forearm's bone, or of the arm where a rig has no such bone
			float volume = (max.x - min.x) * (max.y - min.y) * (max.z - min.z);
			if (isForearm && !forearm.onItsBone || isForearm == forearm.onItsBone && (forearm.box == null || volume > forearm.volume)) {
				forearm.onItsBone = isForearm;
				forearm.volume = volume;
				forearm.box = box;
			}
		}
		for (Map.Entry<String, ModelPart> child : part.children.entrySet()) {
			// some rigs keep its boxes in groups under the bone
			collectBoxes(child.getValue(), isForearm || child.getKey().endsWith("_arm_bend") || child.getKey().endsWith("ForeArm"),
					poseStack, boxes, forearm);
		}
		poseStack.popPose();
	}

	/** Brings the arm at its place into its user's view, or a share of the way there. */
	public void bringIntoView(GuardInView.Move move, float share) {
		joint.fma(share, move.shift());
		moveAndTurn(joint, localPitch.identity().slerp(move.turn(), share));
	}

	private static Vector3f restJoint(ModelPart[] toArm, ModelPart arm) {
		PartPose own = arm.getInitialPose();
		Vector3f joint = new Vector3f(own.x, own.y, own.z);
		for (int i = toArm.length - 1; i >= 0; i--) {
			PartPose rest = toArm[i].getInitialPose();
			joint.mul(_PartPose.xScale(rest), _PartPose.yScale(rest), _PartPose.zScale(rest));
			new Quaternionf().rotationZYX(rest.zRot, rest.yRot, rest.xRot).transform(joint).add(rest.x, rest.y, rest.z);
		}
		return joint;
	}

	/**
	 * The clip keys the look on the shoulder under a turning torso. Pitch around the Stand's
	 * horizontal axis, not the torso's changing local X axis. Keep the stroke and its pivot.
	 */
	public void alignBarragePitch(float viewPitch) {
		String parentName = names[toArm.length - 1];
		boolean keyed = parentName.endsWith("_arm_xrot") || parentName.endsWith("ArmXRot");
		// Rigs without a pitch bone turn the arm itself about the same pivot.
		int shoulder = keyed ? toArm.length - 1 : toArm.length;
		ModelPart look = keyed ? toArm[shoulder] : arm;
		float pitch = keyed ? look.xRot : viewPitch * Mth.DEG_TO_RAD;
		if (pitch == 0) return;
		Quaternionf parent = parentRotation.identity();
		for (int i = 0; i < shoulder; i++) {
			ModelPart part = toArm[i];
			parent.rotateZYX(part.zRot, part.yRot, part.xRot);
		}
		// P * (P^-1 * pitch * P) = pitch * P. As in OfficialPlayerBones, invert XYZ
		// to extract ModelPart's ZYX angles on JOML 1.10.5.
		localPitch.set(parent).conjugate().rotateX(pitch).mul(parent)
				.rotateZYX(look.zRot, look.yRot, keyed ? 0 : look.xRot).conjugate().getEulerAnglesXYZ(SCRATCH);
		look.setRotation(-SCRATCH.x, -SCRATCH.y, -SCRATCH.z);
	}

	/** Bones a pose touches. */
	public int partCount() {
		return parts.length;
	}

	/** The clip's pose at this time on these bones alone. */
	public void pose(RotpAnimDefinition clip, @Nullable AnimMolangVariables molang, float seconds) {
		pose(clip, molang, seconds, 0);
	}

	void pose(RotpAnimDefinition clip, @Nullable AnimMolangVariables molang, float seconds, float swingAmount) {
		pose(clip, molang, seconds, swingAmount, 0);
	}

	/** As above, the arm also rolled by {@code coneRoll} (radians) at the height of the swing. */
	void pose(RotpAnimDefinition clip, @Nullable AnimMolangVariables molang, float seconds, float swingAmount, float coneRoll) {
		ClipChannels channels = clips.get(clip);
		if (channels == null) {
			channels = new ClipChannels(clip, names);
			clips.put(clip, channels);
		}
		channels.evaluateQueries(molang, seconds);
		for (int i = 0; i < parts.length; i++) {
			ModelPart part = parts[i];
			List<IAnimationChannel> keyed = channels.ofPart[i];
			part.resetPose();
			if (hidden[i]) {
				// HiddenModelPartsUtil: a hidden. bone shows while the clip keys it
				part.visible = keyed != null;
			}
			if (keyed != null) {
				for (int c = 0; c < keyed.size(); c++) {
					IAnimationChannel channel = keyed.get(c);
					Vector3f value = RotpAnimDefinition.calcVec(clip, channel, seconds, 1, SCRATCH);
					AnimationChannel.Target target = channel.target();
					if (target == AnimationChannel.Targets.ROTATION) part.offsetRotation(value);
					else if (target == AnimationChannel.Targets.POSITION) part.offsetPos(value);
					else if (target == AnimationChannel.Targets.SCALE) part.offsetScale(value);
				}
			}
		}
		// Official two-handed stroke: gather toward forward before applying the look, preserving the clip's roll.
		arm.xRot = Mth.lerp(swingAmount, arm.xRot, -Mth.HALF_PI);
		arm.yRot = Mth.lerp(swingAmount, arm.yRot, 0);
		arm.zRot = Mth.lerp(swingAmount, arm.zRot, arm.zRot + coneRoll);
		alignBarragePitch(molang != null ? molang.xRot : 0);
		moveToPlace();
	}

	/** Moves the pose to the arm's parent. Render the arm next, inside the caller's pushed pose. */
	public ModelPart enter(PoseStack poseStack) {
		for (ModelPart part : toArm) {
			part.translateAndRotate(poseStack);
		}
		return arm;
	}

	private static final class ClipChannels {
		final List<IAnimationChannel>[] ofPart;
		final KeyframeQuery[] queries;

		@SuppressWarnings("unchecked")
		ClipChannels(RotpAnimDefinition clip, String[] names) {
			ofPart = new List[names.length];
			List<KeyframeQuery> found = new ArrayList<>();
			for (int i = 0; i < names.length; i++) {
				ofPart[i] = clip.boneChannels(names[i]);
				if (ofPart[i] != null) {
					for (IAnimationChannel channel : ofPart[i]) {
						if (channel instanceof AnimationChannelQuery query) {
							for (KeyframeQuery keyframe : query.rotpKeyframes()) {
								if (!keyframe.isNumericLiteral()) {
									found.add(keyframe);
								}
							}
						}
					}
				}
			}
			queries = found.toArray(KeyframeQuery[]::new);
		}

		void evaluateQueries(@Nullable AnimMolangVariables molang, float seconds) {
			if (queries.length == 0) {
				return;
			}
			if (molang != null) AnimMolangQuery.instance.fillContext(molang, seconds);
			else AnimMolangQuery.instance.reset(seconds);
			for (KeyframeQuery query : queries) {
				query.evaluate();
			}
		}
	}
}
