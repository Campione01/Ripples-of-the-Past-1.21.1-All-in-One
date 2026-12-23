package rotp.core.client.entityanim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.joml.Vector3f;

import rotp.core.client.entityanim.molang.animelement.AnimationChannelQuery;
import rotp.core.client.entityanim.molang.animelement.IAnimationChannel;
import rotp.core.client.entityanim.molang.animelement.KeyframeQuery;
import rotp.core.client.entityrender.stand.LeftRapier;
import rotp.core.util.functions.FloatUtils;

import net.minecraft.Util;
import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.world.entity.HumanoidArm;

public record AnimationMirror(HumanoidArm defaultSide, float start, float end) {
	
	public static void doMirroringOnAnimSet(Map<String, List<RotpAnimDefinition>> anims) {
		Map<String, List<RotpAnimDefinition>> toAdd = null;
		
		var animEntryIter = anims.entrySet().iterator();
		while (animEntryIter.hasNext()) {
			var animEntry = animEntryIter.next();
			List<RotpAnimDefinition> enumeratedAnims = animEntry.getValue();
			
			boolean hasMirrored = false;
			for (int i = 0; i < enumeratedAnims.size() && !hasMirrored; i++) {
				RotpAnimDefinition anim = enumeratedAnims.get(i);
				hasMirrored = anim.animationMirror != null;
			}
			
			if (hasMirrored) {
				String animName = animEntry.getKey();
				animEntryIter.remove();
				
				List<RotpAnimDefinition> leftSideAnims = new ArrayList<>(enumeratedAnims.size());
				List<RotpAnimDefinition> rightSideAnims = new ArrayList<>(enumeratedAnims.size());
				
				for (int i = 0; i < enumeratedAnims.size(); i++) {
					RotpAnimDefinition anim = enumeratedAnims.get(i);
					if (anim.animationMirror != null) {
						AnimationMirror mirroring = anim.animationMirror;
						switch (mirroring.defaultSide) {
							case LEFT -> {
								leftSideAnims.add(anim);
								rightSideAnims.add(anim.copyWithAnim(mirror(anim.boneAnimations, mirroring.start, mirroring.end)));
							}
							case RIGHT -> {
								leftSideAnims.add(anim.copyWithAnim(mirror(anim.boneAnimations, mirroring.start, mirroring.end)));
								rightSideAnims.add(anim);
							}
						}
					}
					else {
						leftSideAnims.add(anim);
						rightSideAnims.add(anim);
					}
				}
				
				if (toAdd == null) toAdd = new HashMap<>();
				toAdd.put(animName + "_left", leftSideAnims);
				toAdd.put(animName + "_right", rightSideAnims);
			}
		}
		
		// a mirrored trunk does not meet a head written for the other hand: a clip file may write that hand itself
		if (toAdd != null) toAdd.forEach(anims::putIfAbsent);
	}


	public static Map<String, List<IAnimationChannel>> mirror(Map<String, List<IAnimationChannel>> keyframes, float startInclusive, float endInclusive) {
		Map<String, Map<AnimationChannel.Target, List<KeyframeQuery>>> mirrored = new HashMap<>();

		for (var modelPartEntry : keyframes.entrySet()) {
			String partName = modelPartEntry.getKey();
			String partNameOpposite = 
					partName.startsWith("left_") ? 
							"right_" + partName.substring(5) : 
					partName.startsWith("right_") ? 
							"left_" + partName.substring(6) : 
					partName;
			List<IAnimationChannel> originalKeyframes = modelPartEntry.getValue();
			
			for (IAnimationChannel _channel : originalKeyframes) {
				AnimationChannelQuery channel = (AnimationChannelQuery) _channel;
				AnimationChannel.Target channelTarget = channel.target();
				KeyframeQuery[] chKeyframes = channel.rotpKeyframes();
				for (KeyframeQuery keyframe : chKeyframes) {
					String mirroredModelPartName;
					KeyframeQuery mirroredKeyframe;
					
					float time = keyframe.getKeyframe().timestamp();
					if (time >= startInclusive && time <= endInclusive) {
						mirroredModelPartName = partNameOpposite;
						mirroredKeyframe = mirror(channelTarget, keyframe);
					}
					else {
						mirroredModelPartName = partName;
						mirroredKeyframe = keyframe;
					}
					
					mirrored.computeIfAbsent(mirroredModelPartName, __ -> new HashMap<>())
							.computeIfAbsent(channelTarget, ___ -> new ArrayList<>())
							.add(mirroredKeyframe);
				}
			}
			
		}
		
		Map<String, List<IAnimationChannel>> mirroredResult = mirrored.entrySet().stream().collect(Collectors.toMap(
				Map.Entry::getKey, 
				modelPartEntry -> modelPartEntry.getValue().entrySet().stream().map(
						channelEntry -> (IAnimationChannel) new AnimationChannelQuery(
								channelEntry.getKey(), 
								Util.make(
										channelEntry.getValue(), list -> 
										list.sort(FloatUtils.comparingDouble(keyframe -> keyframe.getKeyframe().timestamp())))
								.toArray(KeyframeQuery[]::new))).toList()));
		return mirroredResult;
	}

	/**
	 * A whole clip for the other hand. Unlike {@link #mirror} it also mirrors the values that read the look, and it hands
	 * Silver Chariot's rapier over: that one's bones have no side in their names while it is in its usual hand.
	 */
	static Map<String, List<IAnimationChannel>> otherHand(Map<String, List<IAnimationChannel>> bones) {
		Map<String, List<IAnimationChannel>> mirrored = new HashMap<>();
		bones.forEach((bone, channels) -> mirrored.put(otherHandBone(bone), channels.stream().map(AnimationMirror::otherHand).toList()));
		return mirrored;
	}

	/**
	 * A clip of Silver Chariot's own for two blades: the other hand turns its one as the mirror image of the rapier, and the
	 * sword, which hangs at its hand's item bone, turns there as the rapier would.
	 */
	static Map<String, List<IAnimationChannel>> withSecondSword(Map<String, List<IAnimationChannel>> bones, HumanoidArm swordArm) {
		Map<String, List<IAnimationChannel>> both = new HashMap<>(bones);
		bones.forEach((bone, channels) -> {
			if (bone.startsWith(LeftRapier.RAPIER) || bone.startsWith(LeftRapier.LEFT + LeftRapier.RAPIER)) {
				both.putIfAbsent(otherHandBone(bone), channels.stream().map(AnimationMirror::otherHand).toList());
			}
		});
		boolean left = swordArm == HumanoidArm.LEFT;
		List<IAnimationChannel> rapier = both.get(left ? LeftRapier.LEFT + LeftRapier.RAPIER : LeftRapier.RAPIER);
		if (rapier != null) {
			both.putIfAbsent(left ? "left_item" : "right_item", rapier);
		}
		return both;
	}

	/** A clip's bones, but one arm and what its hand holds from another clip. */
	static Map<String, List<IAnimationChannel>> withArmOf(Map<String, List<IAnimationChannel>> bones, HumanoidArm arm,
			Map<String, List<IAnimationChannel>> other) {
		Map<String, List<IAnimationChannel>> mixed = new HashMap<>(bones);
		mixed.keySet().removeIf(bone -> isOfArm(bone, arm));
		other.forEach((bone, channels) -> {
			if (isOfArm(bone, arm)) {
				mixed.put(bone, channels);
			}
		});
		return mixed;
	}

	// the rigs keep either the core's bone names or 1.16's (leftForeArm, "left hand"), some with fingers
	private static final Pattern ARM_BONE = Pattern.compile(
			"(left|right)[_ ]?(arm|forearm|hand|finger|index|middle|thumb|palm|shoulder|item).*", Pattern.CASE_INSENSITIVE);
	private static final Pattern SIDE = Pattern.compile("^(left|right)(?=[_ A-Z])|(?<=_)(left|right)$");

	private static boolean isOfArm(String bone, HumanoidArm arm) {
		boolean left = arm == HumanoidArm.LEFT;
		return ARM_BONE.matcher(bone).matches() ? bone.startsWith("left") == left
				: bone.startsWith(left ? LeftRapier.LEFT + LeftRapier.RAPIER : LeftRapier.RAPIER);
	}

	private static IAnimationChannel otherHand(IAnimationChannel channel) {
		return new AnimationChannelQuery(channel.target(), Arrays.stream(((AnimationChannelQuery) channel).rotpKeyframes())
				.map(keyframe -> keyframe.forOtherHand(channel.target())).toArray(KeyframeQuery[]::new));
	}

	/** The same bone of the other side in any of the rigs' ways to name one; a bone without a side is its own. */
	public static String otherHandBone(String bone) {
		if (bone.startsWith(LeftRapier.RAPIER)) {
			return LeftRapier.LEFT + bone;
		}
		if (bone.startsWith(LeftRapier.LEFT + LeftRapier.RAPIER)) {
			return bone.substring(LeftRapier.LEFT.length());
		}
		Matcher side = SIDE.matcher(bone);
		return side.find() ? bone.substring(0, side.start()) + ("left".equals(side.group()) ? "right" : "left")
				+ bone.substring(side.end()) : bone;
	}

	public static KeyframeQuery mirror(AnimationChannel.Target target, KeyframeQuery keyframe) {
		Keyframe vanillaKeyframe = keyframe.getKeyframe();
		KeyframeQuery copy = keyframe.copy();
		Vector3f vec = mirrorVec(target, vanillaKeyframe.target());
		copy.getKeyframe().target().set(vec);
		return copy;
	}

	public static Vector3f mirrorVec(AnimationChannel.Target channelTarget, Vector3f vec) {
		if (channelTarget == AnimationChannel.Targets.ROTATION) {
			return new Vector3f(vec.x, -vec.y, -vec.z);
		}
		else if (channelTarget == AnimationChannel.Targets.POSITION) {
			return new Vector3f(-vec.x, vec.y, vec.z);
		}
		else {
			return new Vector3f(vec);
		}
	}

}
