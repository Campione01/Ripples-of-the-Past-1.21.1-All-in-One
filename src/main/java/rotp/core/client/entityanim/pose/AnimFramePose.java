package rotp.core.client.entityanim.pose;

import java.util.HashMap;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.client.entityanim.action.ActionAnimationTiming;
import rotp.core.compat.v1_21_4.missingmethods._PartPose;
import rotp.core.util.functions.MathUtil;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;

public class AnimFramePose {
	private static final Vector3f ZERO_OFFSET = new Vector3f();
	protected Map<String, ModelPartFrame> modelPartCache = new HashMap<>();
	public Map<String, ModelPartFrame> pose = new HashMap<>();
	public float blendWeight = 1;
	/**
	 * In a JoJo pose, the X turns of the official rig's bones down to the lower torso, summed as official does for the coat.
	 * NaN in any other clip. The folded body part cannot give it back: past a quarter turn its X angle is another one.
	 */
	public float jojoPoseLeanXRot = Float.NaN;
	/** The clip is made for a held item, so its keys on the item points move an ordinary item too, not only a Stand's weapon. */
	public boolean movesHeldItem;
	
	/** The render thread's scratch pose. Any other thread calculates poses through its own instance. */
	public static AnimFramePose reused = new AnimFramePose();

	public ModelPartFrame getForModelPart(String modelPartName) {
		// Neither map is synchronised, so an instance belongs to a single thread. Letting the
		// resource-reload workers share the render thread's is what used to throw on F3+T.
		return this.pose.computeIfAbsent(modelPartName, __ -> modelPartCache
				.computeIfAbsent(modelPartName, ___ -> new ModelPartFrame()));
	}
	
	public ModelPartFrame getIfPresent(String modelPartName) {
		return this.pose.get(modelPartName);
	}
	
	
	public AnimFramePose clear() {
		for (ModelPartFrame obj : pose.values()) {
			obj.clear();
		}
		pose.clear();
		blendWeight = 1;
		jojoPoseLeanXRot = Float.NaN;
		movesHeldItem = false;
		return this;
	}
	
	public void copyTo(AnimFramePose destPose) {
		destPose.clear();
		destPose.blendWeight = blendWeight;
		destPose.jojoPoseLeanXRot = jojoPoseLeanXRot;
		destPose.movesHeldItem = movesHeldItem;
		for (var modelPartPose : this.pose.entrySet()) {
			modelPartPose.getValue().copyTo(destPose.getForModelPart(modelPartPose.getKey()));
		}
	}
	
	public AnimFramePose deepCopy() {
		AnimFramePose copy = new AnimFramePose();
		copy.blendWeight = blendWeight;
		copy.jojoPoseLeanXRot = jojoPoseLeanXRot;
		copy.movesHeldItem = movesHeldItem;
		for (var modelPartEntry : pose.entrySet()) {
			copy.pose.put(modelPartEntry.getKey(), modelPartEntry.getValue().deepCopy());
		}
		return copy;
	}

	/** Blends bone offsets, treating a bone absent from either pose as its unanimated pivot. */
	public void blendToward(AnimFramePose target, float weight) {
		for (String bone : target.pose.keySet()) {
			getForModelPart(bone);
		}
		for (var entry : pose.entrySet()) {
			ModelPartFrame from = entry.getValue();
			ModelPartFrame to = target.getIfPresent(entry.getKey());
			from.positionOffset.lerp(to != null ? to.positionOffset : ZERO_OFFSET, weight);
			from.scaleOffset.lerp(to != null ? to.scaleOffset : ZERO_OFFSET, weight);
			Vector3f destRot = to != null ? to.rotationOffset : ZERO_OFFSET;
			from.rotationOffset.add(
					MathUtil.wrapRadians(destRot.x - from.rotationOffset.x) * weight,
					MathUtil.wrapRadians(destRot.y - from.rotationOffset.y) * weight,
					MathUtil.wrapRadians(destRot.z - from.rotationOffset.z) * weight);
		}
	}

	/** Adds (to - from) * weight to the bone offsets, treating a bone absent from any of the poses as its unanimated pivot. */
	public void addDifference(AnimFramePose to, AnimFramePose from, float weight) {
		for (String bone : to.pose.keySet()) {
			getForModelPart(bone);
		}
		for (String bone : from.pose.keySet()) {
			getForModelPart(bone);
		}
		for (var entry : pose.entrySet()) {
			ModelPartFrame frame = entry.getValue();
			ModelPartFrame a = to.getIfPresent(entry.getKey());
			ModelPartFrame b = from.getIfPresent(entry.getKey());
			ActionAnimationTiming.addDifference(frame.positionOffset, a != null ? a.positionOffset : ZERO_OFFSET,
					b != null ? b.positionOffset : ZERO_OFFSET, weight, false);
			ActionAnimationTiming.addDifference(frame.scaleOffset, a != null ? a.scaleOffset : ZERO_OFFSET,
					b != null ? b.scaleOffset : ZERO_OFFSET, weight, false);
			ActionAnimationTiming.addDifference(frame.rotationOffset, a != null ? a.rotationOffset : ZERO_OFFSET,
					b != null ? b.rotationOffset : ZERO_OFFSET, weight, true);
		}
	}
	
	
	public static class ModelPartFrame {
		public Vector3f positionOffset = new Vector3f();
		public Vector3f rotationOffset = new Vector3f();
		public Vector3f scaleOffset = new Vector3f();
		
		public void clear() {
			this.positionOffset.set(0, 0, 0);
			this.rotationOffset.set(0, 0, 0);
			this.scaleOffset.set(0, 0, 0);
		}
		
		public void apply(ModelPart modelPart) {
			if (!modelPart.visible) return;
			
			PartPose initialPose = modelPart.getInitialPose();
			modelPart.xRot = initialPose.xRot;
			modelPart.yRot = initialPose.yRot;
			modelPart.zRot = initialPose.zRot;
			modelPart.x = initialPose.x;
			modelPart.y = initialPose.y;
			modelPart.z = initialPose.z;
			modelPart.xScale = _PartPose.xScale(initialPose);
			modelPart.yScale = _PartPose.yScale(initialPose);
			modelPart.zScale = _PartPose.zScale(initialPose);
			
			modelPart.offsetPos(this.positionOffset);
			modelPart.offsetRotation(this.rotationOffset);
			modelPart.offsetScale(this.scaleOffset);
		}
		
		public void apply(ModelPart modelPart, float blendWeight, boolean normalizeHeadYaw) {
			if (!modelPart.visible || blendWeight <= 0) return;
			if (blendWeight >= 1) {
				apply(modelPart);
				return;
			}
			// Vanilla setupAnim has already supplied the destination pose for this frame.
			PartPose initialPose = modelPart.getInitialPose();
			modelPart.xRot = Mth.lerp(blendWeight, modelPart.xRot, initialPose.xRot + rotationOffset.x());
			modelPart.yRot = Mth.lerp(blendWeight,
					normalizeHeadYaw ? MathUtil.wrapRadians(modelPart.yRot) : modelPart.yRot,
					initialPose.yRot + rotationOffset.y());
			modelPart.zRot = Mth.lerp(blendWeight, modelPart.zRot, initialPose.zRot + rotationOffset.z());
			modelPart.x = Mth.lerp(blendWeight, modelPart.x, initialPose.x + positionOffset.x());
			modelPart.y = Mth.lerp(blendWeight, modelPart.y, initialPose.y + positionOffset.y());
			modelPart.z = Mth.lerp(blendWeight, modelPart.z, initialPose.z + positionOffset.z());
			modelPart.xScale = Mth.lerp(blendWeight, modelPart.xScale, _PartPose.xScale(initialPose) + scaleOffset.x());
			modelPart.yScale = Mth.lerp(blendWeight, modelPart.yScale, _PartPose.yScale(initialPose) + scaleOffset.y());
			modelPart.zScale = Mth.lerp(blendWeight, modelPart.zScale, _PartPose.zScale(initialPose) + scaleOffset.z());
		}

		public void set(Vector3f value, AnimationChannel.Target target) {
			if (target == AnimationChannel.Targets.ROTATION)		this.rotationOffset.set(value);
			else if (target == AnimationChannel.Targets.POSITION)	this.positionOffset.set(value);
			else if (target == AnimationChannel.Targets.SCALE)		this.scaleOffset.set(value);
		}
		
		public Vector3f getForTarget(AnimationChannel.Target target) {
			if (target == AnimationChannel.Targets.ROTATION)		return rotationOffset;
			else if (target == AnimationChannel.Targets.POSITION) 	return positionOffset;
			else if (target == AnimationChannel.Targets.SCALE) 		return scaleOffset;
			throw new IllegalStateException();
		}
		
		public void copyTo(ModelPartFrame dest) {
			dest.positionOffset.set(this.positionOffset);
			dest.rotationOffset.set(this.rotationOffset);
			dest.scaleOffset.set(this.scaleOffset);
		}
		
		public ModelPartFrame deepCopy() {
			ModelPartFrame copy = new ModelPartFrame();
			copy.positionOffset.set(this.positionOffset);
			copy.rotationOffset.set(this.rotationOffset);
			copy.scaleOffset.set(this.scaleOffset);
			return copy;
		}
		
	}
}
