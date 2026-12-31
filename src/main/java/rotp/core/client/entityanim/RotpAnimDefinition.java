package rotp.core.client.entityanim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.client.entityanim.PreFrameEntityAnimCalc.LivingAnimState;
import rotp.core.client.entityanim.action.ActionAnimationTiming;
import rotp.core.client.entityanim.action.AnimActionPhase;
import rotp.core.client.entityanim.action.AnimInstructionTimelines;
import rotp.core.client.entityanim.action.AnimObjTimeline;
import rotp.core.client.entityanim.barrage.AfterimageRule;
import rotp.core.client.entityanim.molang.AnimMolangQuery;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.molang.animelement.AnimationChannelQuery;
import rotp.core.client.entityanim.molang.animelement.IAnimationChannel;
import rotp.core.client.entityanim.molang.animelement.KeyframeQuery;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.client.entityrender.HiddenModelPartsUtil;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.objects_java.OptionalFloat;
import rotp.core.compat.v1_21_4.OldPlayerModelJank;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import com.google.common.collect.Maps;

import it.unimi.dsi.fastutil.floats.Float2ObjectMap;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.floats.FloatList;
import it.unimi.dsi.fastutil.floats.FloatListIterator;
import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

public class RotpAnimDefinition {
	public final float lengthInSeconds;
	public final OptionalFloat loopBackTo;
	protected final Map<String, List<IAnimationChannel>> boneAnimations;
	protected final List<KeyframeQuery> queries;
	public final AnimInstructionTimelines instructionTimelines;
	/** Playback clock; carries the 1.16 SpeedModifier value from the clip's "anim_speed" timeline key. */
	public final ClipClock clock;
	@Nullable public List<AnimFramePose> coolPoses;
	@Nullable public AnimationMirror animationMirror;
	@Nullable private float[][] armStrokePeaks;
	private float armStrokeLoopSeconds;
	// null until it is asked for
	@Nullable private Optional<HumanoidArm> strikingArm;
	@Nullable private Float blowSeconds;
	@Nullable private Float furthestOutSeconds;
	@Nullable private RotpAnimDefinition mirrored;
	private final RotpAnimDefinition[] withSecondSword = new RotpAnimDefinition[HumanoidArm.values().length];
	@Nullable private Map<OtherArm, RotpAnimDefinition> withOtherArm;
	
//	public float animTime;
	
	public RotpAnimDefinition(float lengthInSeconds, OptionalFloat loopBackTo, Map<String, List<IAnimationChannel>> boneAnimations, 
			AnimInstructionTimelines instructionTimelines, @Nullable List<AnimFramePose> coolPoses) {
		this.lengthInSeconds = lengthInSeconds;
		this.loopBackTo = loopBackTo;
		
		this.boneAnimations = boneAnimations;
		this.queries = boneAnimations.entrySet().stream().flatMap(entry -> entry.getValue().stream())
				.map(channel -> (AnimationChannelQuery) channel)
				.flatMap(channel -> Arrays.stream(channel.rotpKeyframes()))
				.filter(keyframe -> !keyframe.isNumericLiteral())
				.toList();
		
		this.instructionTimelines = instructionTimelines;
		this.clock = ClipClock.of(lengthInSeconds, loopBackTo, instructionTimelines);
		this.coolPoses = coolPoses;
	}
	
	public RotpAnimDefinition copyWithAnim(Map<String, List<IAnimationChannel>> boneAnimations) {
		RotpAnimDefinition copy = new RotpAnimDefinition(lengthInSeconds, loopBackTo, boneAnimations, 
				instructionTimelines, this.coolPoses);
		return copy;
	}

	/** This clip for the other hand ({@link AnimationMirror#otherHand}), made once; that one's is this clip again. */
	public RotpAnimDefinition mirrored() {
		if (mirrored == null) {
			mirrored = copyWithAnim(AnimationMirror.otherHand(boneAnimations));
			mirrored.mirrored = this;
		}
		return mirrored;
	}

	/** This clip of Silver Chariot's with a second sword in that arm's hand ({@link AnimationMirror#withSecondSword}), made once. */
	RotpAnimDefinition withSecondSword(HumanoidArm swordArm) {
		RotpAnimDefinition made = withSecondSword[swordArm.ordinal()];
		if (made == null) {
			made = copyWithAnim(AnimationMirror.withSecondSword(boneAnimations, swordArm));
			withSecondSword[swordArm.ordinal()] = made;
		}
		return made;
	}

	private record OtherArm(HumanoidArm arm, RotpAnimDefinition clip) {}

	/** This clip with one arm, and what its hand holds, from another clip; made once for each. */
	RotpAnimDefinition withArmOf(HumanoidArm arm, RotpAnimDefinition clip) {
		if (withOtherArm == null) {
			withOtherArm = new HashMap<>();
		}
		return withOtherArm.computeIfAbsent(new OtherArm(arm, clip),
				key -> copyWithAnim(AnimationMirror.withArmOf(boneAnimations, arm, clip.boneAnimations)));
	}
	
	public void initStaticPoses(FloatList poseTimestamps) {
		if (poseTimestamps != null) {
			coolPoses = new ArrayList<>(poseTimestamps.size());
			// This runs on a resource-reload worker while the render thread keeps drawing the old
			// models, so it writes the frame through its own scratch, not the render thread's.
			// (evaluateQueries goes through AnimMolangQuery.instance, whose query context is
			// per-thread for the same reason.)
			AnimFramePose posesOffThread = new AnimFramePose();
			Vector3f lerpTargetOffThread = new Vector3f();
			FloatListIterator iter = poseTimestamps.iterator();
			while (iter.hasNext()) {
				float timestamp = iter.nextFloat();
				AnimFramePose frame = calcAnimPose(null, null, timestamp, 1, posesOffThread, lerpTargetOffThread);
				frame = frame.deepCopy();
				coolPoses.add(frame);
			}
		}
	}


	public AnimFramePose calcAnimPose(@Nullable AnimMolangVariables animVariables,
			@Nullable AnimFramePose prevPunchPose, float seconds, float animSpeed) {
		return calcAnimPose(animVariables, prevPunchPose, seconds, animSpeed, AnimFramePose.reused, TARGET);
	}

	/**
	 * Writes the frame through caller-supplied scratch instead of the shared static ones, so that a
	 * thread other than the render thread can calculate a pose without corrupting a frame in flight.
	 */
	public AnimFramePose calcAnimPose(@Nullable AnimMolangVariables animVariables,
			@Nullable AnimFramePose prevPunchPose, float seconds, float animSpeed,
			AnimFramePose destPose, Vector3f lerpTarget) {
		evaluateQueries(animVariables, seconds);
		AnimFramePose frame = destPose.clear();

		Map<String, List<IAnimationChannel>> anim = SmoothPunchComboAnimTransition.transition(boneAnimations, prevPunchPose);
		for (Map.Entry<String, List<IAnimationChannel>> entry : anim.entrySet()) {
			ModelPartFrame modelPartPose = frame.getForModelPart(entry.getKey());
			for (IAnimationChannel tf : entry.getValue()) {
				Vector3f vec = calcVec(this, tf, seconds, animSpeed, lerpTarget);
				modelPartPose.set(vec, tf.target());
			}
		}
		return frame;
	}

	/** What the head takes of one axis of the look; limit as StandSkin#getHeadLookLimit, axis 0 up and down, 1 sideways. */
	public static float limitedLook(float degrees, @Nullable float[] limit, int axis) {
		return limit != null ? Mth.clamp(degrees, -limit[axis], limit[axis]) : degrees;
	}

	/**
	 * 1.16 TuskModel limited its head after the pose, and the arms and trunk went on reading the whole look: only the bones
	 * that carry the look are posed again, with the limited look. Their numbers are the clip's, so the seams hold.
	 */
	public void limitHeadLook(AnimFramePose frame, AnimMolangVariables animVariables, float[] limit,
			@Nullable AnimFramePose prevPunchPose, float seconds, float animSpeed) {
		float xRot = animVariables.xRot;
		float yRot = animVariables.yRot;
		animVariables.xRot = limitedLook(xRot, limit, 0);
		animVariables.yRot = limitedLook(yRot, limit, 1);
		if (animVariables.xRot == xRot && animVariables.yRot == yRot) {
			return;
		}
		calcAnimPose(animVariables, prevPunchPose, seconds, animSpeed, LIMITED_HEAD_POSE, LIMITED_HEAD_TARGET);
		for (String bone : LOOK_BONES) {
			ModelPartFrame limited = LIMITED_HEAD_POSE.getIfPresent(bone);
			ModelPartFrame posed = frame.getIfPresent(bone);
			if (limited != null && posed != null) {
				posed.rotationOffset.set(limited.rotationOffset);
			}
		}
		animVariables.xRot = xRot;
		animVariables.yRot = yRot;
		// the barrage's afterimages read this clip's keyframes later in the frame
		evaluateQueries(animVariables, seconds);
	}

	public static void animate(Model model, AnimFramePose frame) {
		HumanoidModel<?> humanoidModelCast = model instanceof HumanoidModel __ ? __ : null;
		Model_1_21_2plus backportModelCast = (Model_1_21_2plus) model;
		ModelWithExtraFeatures rotpModelCast = (ModelWithExtraFeatures) model;
		
		for (var modelPartEntry : frame.pose.entrySet()) {
			String modelPartName = modelPartEntry.getKey();
			ModelPart modelPart = getModelPart(modelPartName, model, humanoidModelCast, backportModelCast);
			if (modelPart != null) {
				HiddenModelPartsUtil.onAnimate(rotpModelCast, modelPart);
				// a hidden limb of a wearer still carries its armor, its clothes, the held item and the disguise drawn in its place
				if (modelPart.visible || humanoidModelCast != null) {
					modelPartEntry.getValue().apply(modelPart, frame.blendWeight, "head".equals(modelPartName));
				}
			}
		}

		if (humanoidModelCast != null) {
			OldPlayerModelJank._onAnimate(humanoidModelCast);
		}
	}
	
	@Deprecated
	public AnimFramePose animate(Model model, LivingEntity entity, 
			LivingComponentAction actionComponent, float seconds, float animSpeed, float partialTick) {
		AnimFramePose frame = calcAnimPose(AnimMolangVariables.extract(entity, partialTick), 
				actionComponent != null ? actionComponent.clPrevPunchPose : null, seconds, animSpeed);
		animate(model, frame);
		return frame;
	}
	
	@Deprecated
	public AnimFramePose animate(Model model, @Nullable AnimMolangVariables animVariables, 
			@Nullable AnimFramePose prevPunchPose, float seconds, float animSpeed) {
		AnimFramePose frame = calcAnimPose(animVariables, prevPunchPose, seconds, animSpeed);
		animate(model, frame);
		return frame;
	}
	

	public static ModelPart getModelPart(String animBoneName, Model model, @Nullable HumanoidModel<?> humanoidModelCast, @Nullable Model_1_21_2plus rotpModelCast) {
		if (humanoidModelCast != null) {
			ModelPart playerModelPart = PlayerModelBends.getModelPartForPlayerAnim(humanoidModelCast, animBoneName);
			if (playerModelPart != null) {
				return playerModelPart;
			}
		}
		if (rotpModelCast != null) {
			Optional<ModelPart> modelPart = rotpModelCast.jojo_ripples$getAnyDescendantWithName(animBoneName);
			if (modelPart.isPresent()) return modelPart.get();
		}
		return null;
	}
	
	
	/**
	 * @return action anim time in seconds
	 */
	public float getAnimTime(LivingAnimState entityAction) {
		float animSeconds = 0;
		entityAction.recoveryIdleBlend = 0;
		entityAction.cutWindupShare = 0;

		boolean appliedPhaseAnim = false;
		boolean usePhaseTime = entityAction.actionPhase != null && this.instructionTimelines.phases != null;
		if (usePhaseTime) {
			ActionPhase taskPhase = sectionOf(entityAction.actionPhase);

			Float2ObjectMap.Entry<AnimActionPhase> curPhase = null;
			Float2ObjectMap.Entry<AnimActionPhase> nextPhase = null;

			@Nonnull Float2ObjectMap.Entry<AnimActionPhase> iterPrevPhase = null;
			for (Float2ObjectMap.Entry<AnimActionPhase> animPhase : this.instructionTimelines.phases.getEntries()) {
				if (taskPhase.ordinal() < animPhase.getValue().phase.ordinal()) {
					curPhase = iterPrevPhase;
					nextPhase = animPhase;
					break;
				}
				iterPrevPhase = animPhase;
			}
			if (iterPrevPhase == null) {
				usePhaseTime = false;
			}
			else {
				ActionPhase lastAnimPhase = iterPrevPhase.getValue().phase;
				if (curPhase == null) {
					if (taskPhase == lastAnimPhase) {
						curPhase = iterPrevPhase;
					}
				}
				if (curPhase != null) {
					float curPhaseTime = curPhase.getFloatKey();
					float nextPhaseTime = nextPhase != null ? nextPhase.getFloatKey() : this.lengthInSeconds;
					switch (curPhase.getValue().timeAnimMode) {
						case FIT_PHASE_LENGTH -> {
							animSeconds = ActionAnimationTiming.fitPhase(entityAction.actionPhase, curPhaseTime, nextPhaseTime,
									entityAction.phaseLength, entityAction.phaseCompletion);
							if (entityAction.actionPhase == ActionPhase.RECOVERY) {
								entityAction.recoveryIdleBlend = ActionAnimationTiming.recoveryIdleBlend(nextPhaseTime - curPhaseTime,
										entityAction.phaseLength, entityAction.phaseCompletion);
							}
							else if (entityAction.actionPhase == ActionPhase.WINDUP) {
								entityAction.cutWindupShare = ActionAnimationTiming.cutWindupShare(nextPhaseTime - curPhaseTime,
										entityAction.phaseLength, entityAction.phaseCompletion);
								entityAction.cutWindupStart = ActionAnimationTiming.fitPhase(ActionPhase.WINDUP, curPhaseTime, nextPhaseTime,
										entityAction.phaseLength, 0);
							}
							appliedPhaseAnim = true;
						}
						case CONSTANT_LENGTH -> {
							float phaseSecs = clock.elapsed(entityAction.phaseTime);
							animSeconds = curPhaseTime + phaseSecs;
//							if (entity != null && animSeconds >= this.animation.lengthInSeconds()) {
//								entity.onSetPoseAnimEnded();
//							}
							appliedPhaseAnim = true;
						}
						case LOOP_BACK -> {
							// A clip may play its windup at the start of the real PERFORM phase. Afterimages sample the loop directly.
							boolean visualWindup = taskPhase == ActionPhase.PERFORM && entityAction.phaseLength > 0
									&& instructionTimelines.getNumericTimelineVal("visual_windup", 0) > 0;
							animSeconds = ActionAnimationTiming.loopPhase(entityAction.phaseTime, clock.speed, curPhaseTime,
									nextPhaseTime, curPhase.getValue().loopBackTo, visualWindup);
							appliedPhaseAnim = true;
						}
					}
				}
				else if (taskPhase.ordinal() > lastAnimPhase.ordinal()) {
					animSeconds = this.lengthInSeconds;
					appliedPhaseAnim = true;
				}
			}
		}

		if (!appliedPhaseAnim) {
			float time = usePhaseTime ? entityAction.phaseTime : entityAction.time;
			animSeconds = getAnimTime(time);
		}
		return animSeconds;
	}
	
	/**
	 * A clip with a charge section of its own draws the charge in it; 1.16's clips, which have none, draw it in their windup.
	 */
	private ActionPhase sectionOf(ActionPhase phase) {
		if (phase != ActionPhase.BUTTON_CHARGE) {
			return phase;
		}
		for (Float2ObjectMap.Entry<AnimActionPhase> section : instructionTimelines.phases.getEntries()) {
			if (section.getValue().phase == ActionPhase.BUTTON_CHARGE) {
				return phase;
			}
		}
		return ActionPhase.WINDUP;
	}

	/**
	 * @return anim time in seconds
	 */
	public float getAnimTime(float ticks) {
		return clock.seconds(ticks);
	}
	

	/** The channels this clip keys on a bone; null if none. */
	@Nullable
	public List<IAnimationChannel> boneChannels(String bone) {
		return boneAnimations.get(bone);
	}

	/**
	 * Seconds after its looping PERFORM starts that this clip has the arm's fist furthest out, not before the given time;
	 * NaN when the clip has no such section or the arm does not strike in it. Read once from the clip's arm keys, so a
	 * reworked clip needs nothing else.
	 */
	public float armStrokeSeconds(HumanoidArm side, float notBeforeSeconds) {
		if (armStrokePeaks == null) {
			readArmStrokes();
		}
		return AfterimageRule.strokeAtOrAfter(armStrokePeaks[side == HumanoidArm.LEFT ? 0 : 1], armStrokeLoopSeconds, notBeforeSeconds);
	}

	public boolean strokesArms() {
		if (armStrokePeaks == null) {
			readArmStrokes();
		}
		return armStrokePeaks[0].length > 0 || armStrokePeaks[1].length > 0;
	}

	private void readArmStrokes() {
		float start = Float.NaN;
		float end = lengthInSeconds;
		float loopFrom = 0;
		if (instructionTimelines.phases != null) {
			for (Float2ObjectMap.Entry<AnimActionPhase> entry : instructionTimelines.phases.getEntries()) {
				AnimActionPhase phase = entry.getValue();
				if (!Float.isNaN(start)) {
					end = entry.getFloatKey();
					break;
				}
				if (phase.phase == ActionPhase.PERFORM && phase.timeAnimMode == AnimActionPhase.Mode.LOOP_BACK) {
					start = entry.getFloatKey();
					loopFrom = phase.loopBackTo;
				}
			}
		}
		armStrokeLoopSeconds = Float.isNaN(start) ? 0 : end - loopFrom;
		armStrokePeaks = Float.isNaN(start)
				? new float[][] { {}, {} }
				: new float[][] { armPeaks(LEFT_ARM_BONES, start, end), armPeaks(RIGHT_ARM_BONES, start, end) };
	}

	private float[] armPeaks(String[][] boneNames, float start, float end) {
		for (String[] names : boneNames) {
			List<IAnimationChannel> arm = boneAnimations.get(names[0]);
			if (arm != null) {
				List<IAnimationChannel> bend = boneAnimations.get(names[1]);
				return armPeaks(arm, bend, start, end);
			}
		}
		return new float[0];
	}

	private float[] armPeaks(List<IAnimationChannel> arm, @Nullable List<IAnimationChannel> bend, float start, float end) {
		IAnimationChannel armRot = channel(arm, AnimationChannel.Targets.ROTATION);
		IAnimationChannel armPos = channel(arm, AnimationChannel.Targets.POSITION);
		IAnimationChannel bendRot = bend != null ? channel(bend, AnimationChannel.Targets.ROTATION) : null;
		List<float[]> keyTimes = new ArrayList<>(2);
		if (armRot != null) keyTimes.add(keyTimes(armRot));
		if (bendRot != null) keyTimes.add(keyTimes(bendRot));
		float[] times = AfterimageRule.sectionKeyTimes(keyTimes, start, end);
		float[] reach = new float[times.length];
		Vector3f armAngles = new Vector3f();
		Vector3f armOffset = new Vector3f();
		Vector3f bendAngles = new Vector3f();
		for (int i = 0; i < times.length; i++) {
			float time = start + times[i];
			armAngles.zero();
			armOffset.zero();
			bendAngles.zero();
			if (armRot != null) calcVec(this, armRot, time, 1, armAngles);
			if (armPos != null) calcVec(this, armPos, time, 1, armOffset);
			if (bendRot != null) calcVec(this, bendRot, time, 1, bendAngles);
			reach[i] = AfterimageRule.reach(armAngles, armOffset, bendAngles);
		}
		return AfterimageRule.strokePeaks(times, reach);
	}

	private static final float BLOW_STEP_SECONDS = 0.05F;
	private static final int BLOW_SAMPLES = 40;
	private static final float STILL_GOING_OUT_PX = 0.1F;
	/** How much stronger the blow of the one striking arm is at least; a finisher with both fists stays below. */
	private static final float ONE_ARMED_BLOW = 1.25F;

	private static final String[] LEFT_LOOK_BONES = { "left_arm_xrot", "leftArmXRot", "left_arm", "leftArm" };
	private static final String[] RIGHT_LOOK_BONES = { "right_arm_xrot", "rightArmXRot", "right_arm", "rightArm" };
	@Nullable private Boolean leftArmFollowsLook;
	@Nullable private Boolean rightArmFollowsLook;

	/**
	 * Whether this clip turns that arm by itself as its Stand looks up and down; most blows of whole Stands do not. Read once
	 * from the clip's keys, before the frame's own pose: the queries are left evaluated for no look.
	 */
	public boolean armFollowsLook(HumanoidArm side) {
		boolean left = side == HumanoidArm.LEFT;
		Boolean follows = left ? leftArmFollowsLook : rightArmFollowsLook;
		if (follows == null) {
			follows = Arrays.stream(left ? LEFT_LOOK_BONES : RIGHT_LOOK_BONES).map(boneAnimations::get)
					.filter(Objects::nonNull).flatMap(List::stream)
					.filter(channel -> channel.target() == AnimationChannel.Targets.ROTATION)
					.flatMap(channel -> Arrays.stream(((AnimationChannelQuery) channel).rotpKeyframes()))
					.anyMatch(RotpAnimDefinition::readsLookUpAndDown);
			if (left) leftArmFollowsLook = follows;
			else rightArmFollowsLook = follows;
		}
		return follows;
	}

	private static boolean readsLookUpAndDown(KeyframeQuery keyframe) {
		if (keyframe.isNumericLiteral()) {
			return false;
		}
		AnimMolangQuery.instance.fillLook(45);
		keyframe.evaluate();
		Vector3f down = new Vector3f(keyframe.getKeyframe().target());
		AnimMolangQuery.instance.fillLook(0);
		keyframe.evaluate();
		return !down.equals(keyframe.getKeyframe().target(), 1);
	}

	/**
	 * The arm a blow's clip strikes with: the one whose fist makes the stronger blow ({@link AfterimageRule#blow}) around the
	 * impact, from halfway through the section before PERFORM to halfway through what follows it; in a barrage the one that
	 * strokes in its loop. Null where both strike alike or none does. Read once from the clip's arm keys, so a reworked clip
	 * needs nothing else.
	 */
	@Nullable
	public HumanoidArm strikingArm() {
		if (strikingArm == null) {
			strikingArm = Optional.ofNullable(readStrikingArm());
		}
		return strikingArm.orElse(null);
	}

	@Nullable
	private HumanoidArm readStrikingArm() {
		if (strokesArms()) {
			boolean left = armStrokePeaks[0].length > 0;
			return left && armStrokePeaks[1].length > 0 ? null : left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		}
		float before = 0;
		float perform = Float.NaN;
		float after = lengthInSeconds;
		if (instructionTimelines.phases != null) {
			for (Float2ObjectMap.Entry<AnimActionPhase> entry : instructionTimelines.phases.getEntries()) {
				if (!Float.isNaN(perform)) {
					after = entry.getFloatKey();
					break;
				}
				if (entry.getValue().phase == ActionPhase.PERFORM) {
					perform = entry.getFloatKey();
				}
				else {
					before = entry.getFloatKey();
				}
			}
		}
		boolean hasPerform = !Float.isNaN(perform);
		float from = hasPerform ? (before + perform) / 2 : 0;
		float to = hasPerform ? (after + lengthInSeconds) / 2 : lengthInSeconds;
		float left = strongestBlow(LEFT_ARM_BONES, from, to);
		float right = strongestBlow(RIGHT_ARM_BONES, from, to);
		if (left == right || Math.max(left, right) < Math.min(left, right) * ONE_ARMED_BLOW) {
			return null;
		}
		return left > right ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
	}

	/**
	 * When the thrust of a blow's {@link #strikingArm} has ended, not before its PERFORM, in seconds of the clip; NaN for a clip
	 * without one such arm or without PERFORM.
	 */
	public float blowSeconds() {
		if (blowSeconds == null) {
			blowSeconds = readBlowSeconds();
		}
		return blowSeconds;
	}

	private float readBlowSeconds() {
		HumanoidArm arm = strikingArm();
		if (arm == null || instructionTimelines.phases == null) {
			return Float.NaN;
		}
		float perform = Float.NaN;
		for (Float2ObjectMap.Entry<AnimActionPhase> entry : instructionTimelines.phases.getEntries()) {
			if (entry.getValue().phase == ActionPhase.PERFORM) {
				perform = entry.getFloatKey();
			}
		}
		if (Float.isNaN(perform)) {
			return Float.NaN;
		}
		for (String[] names : arm == HumanoidArm.LEFT ? LEFT_ARM_BONES : RIGHT_ARM_BONES) {
			List<IAnimationChannel> upper = boneAnimations.get(names[0]);
			List<IAnimationChannel> bend = boneAnimations.get(names[1]);
			if (upper != null || bend != null) {
				// the end of the strongest thrust, then on for as long as the fist still goes out
				float strongest = 0;
				float seconds = perform;
				for (int i = 0; i <= BLOW_SAMPLES; i++) {
					float time = (lengthInSeconds - BLOW_STEP_SECONDS) * i / BLOW_SAMPLES;
					float blow = AfterimageRule.blow(fistAt(upper, bend, time), fistAt(upper, bend, time + BLOW_STEP_SECONDS));
					if (blow > strongest) {
						strongest = blow;
						seconds = time + BLOW_STEP_SECONDS;
					}
				}
				seconds = Math.max(seconds, perform);
				while (seconds + BLOW_STEP_SECONDS <= lengthInSeconds
						&& fistAt(upper, bend, seconds + BLOW_STEP_SECONDS).z < fistAt(upper, bend, seconds).z - STILL_GOING_OUT_PX) {
					seconds += BLOW_STEP_SECONDS;
				}
				return seconds;
			}
		}
		return Float.NaN;
	}

	/** When a fist of a barrage's clip is furthest out, in seconds of the clip: where its arms stay once it is over. */
	public float furthestOutSeconds() {
		if (furthestOutSeconds == null) {
			float furthest = Float.POSITIVE_INFINITY;
			float seconds = 0;
			for (String[][] boneNames : List.of(LEFT_ARM_BONES, RIGHT_ARM_BONES)) {
				for (String[] names : boneNames) {
					List<IAnimationChannel> upper = boneAnimations.get(names[0]);
					List<IAnimationChannel> bend = boneAnimations.get(names[1]);
					if (upper == null && bend == null) continue;
					for (int i = 0; i <= BLOW_SAMPLES; i++) {
						float time = lengthInSeconds * i / BLOW_SAMPLES;
						float ahead = fistAt(upper, bend, time).z;
						if (ahead < furthest) {
							furthest = ahead;
							seconds = time;
						}
					}
					break;
				}
			}
			furthestOutSeconds = seconds;
		}
		return furthestOutSeconds;
	}

	private float strongestBlow(String[][] boneNames, float from, float to) {
		for (String[] names : boneNames) {
			List<IAnimationChannel> arm = boneAnimations.get(names[0]);
			List<IAnimationChannel> bend = boneAnimations.get(names[1]);
			if (arm != null || bend != null) {
				float step = Math.min(BLOW_STEP_SECONDS, to - from);
				float strongest = 0;
				for (int i = 0; i <= BLOW_SAMPLES; i++) {
					float time = from + (to - from - step) * i / BLOW_SAMPLES;
					strongest = Math.max(strongest, AfterimageRule.blow(fistAt(arm, bend, time), fistAt(arm, bend, time + step)));
				}
				return strongest;
			}
		}
		return 0;
	}

	private Vector3f fistAt(@Nullable List<IAnimationChannel> arm, @Nullable List<IAnimationChannel> bend, float seconds) {
		return AfterimageRule.fist(valueAt(arm, AnimationChannel.Targets.ROTATION, seconds),
				valueAt(arm, AnimationChannel.Targets.POSITION, seconds), valueAt(bend, AnimationChannel.Targets.ROTATION, seconds));
	}

	private Vector3f valueAt(@Nullable List<IAnimationChannel> channels, AnimationChannel.Target target, float seconds) {
		IAnimationChannel channel = channels != null ? channel(channels, target) : null;
		Vector3f value = new Vector3f();
		return channel != null ? calcVec(this, channel, seconds, 1, value) : value;
	}

	@Nullable
	private static IAnimationChannel channel(List<IAnimationChannel> channels, AnimationChannel.Target target) {
		for (IAnimationChannel channel : channels) {
			if (channel.target() == target) {
				return channel;
			}
		}
		return null;
	}

	private static float[] keyTimes(IAnimationChannel channel) {
		Keyframe[] keyframes = channel.keyframes();
		float[] times = new float[keyframes.length];
		for (int i = 0; i < times.length; i++) {
			times[i] = keyframes[i].timestamp();
		}
		return times;
	}


	protected static final Vector3f TARGET = new Vector3f();
	// the rigs keep either the core's arm bone names or 1.16's
	private static final String[][] LEFT_ARM_BONES = { { "left_arm", "left_arm_bend" }, { "leftArm", "leftForeArm" } };
	private static final String[][] RIGHT_ARM_BONES = { { "right_arm", "right_arm_bend" }, { "rightArm", "rightForeArm" } };
	private static final String[] LOOK_BONES = { "head", "head_rot" };
	private static final AnimFramePose LIMITED_HEAD_POSE = new AnimFramePose();
	private static final Vector3f LIMITED_HEAD_TARGET = new Vector3f();

	public static Vector3f calcVec(RotpAnimDefinition anim, IAnimationChannel tf, float seconds, float animSpeed) {
		return calcVec(anim, tf, seconds, animSpeed, TARGET);
	}

	public static Vector3f calcVec(RotpAnimDefinition anim, IAnimationChannel tf, float seconds, float animSpeed,
			Vector3f lerpTarget) {
		Keyframe[] keyframes = tf.keyframes();
		Vector3f vec = anim.lerpKeyframes(keyframes, seconds, animSpeed, lerpTarget);
		adjustBlockbenchVec(tf.target(), vec);
		return vec;
	}
	
	// can't move this to parsing because of Molang
	public static void adjustBlockbenchVec(AnimationChannel.Target target, Vector3f vec) {
		if (target == AnimationChannel.Targets.ROTATION) {
			vec.mul(MathUtil.DEG_TO_RAD);
		}
		else if (target == AnimationChannel.Targets.POSITION) {
			vec.mul(1, -1, 1);
		}
		else if (target == AnimationChannel.Targets.SCALE) {
			vec.add(-1, -1, -1);
		}
	}
	
	public Vector3f lerpKeyframes(Keyframe[] keyframes, float seconds, float animSpeed) {
		return lerpKeyframes(keyframes, seconds, animSpeed, TARGET);
	}

	public Vector3f lerpKeyframes(Keyframe[] keyframes, float seconds, float animSpeed, Vector3f lerpTarget) {
		int i = Math.max(0, Mth.binarySearch(0, keyframes.length, index -> seconds <= keyframes[index].timestamp()) - 1);
		int j = Math.min(keyframes.length - 1, i + 1);
		Keyframe keyframe = keyframes[i];
		Keyframe keyframe2 = keyframes[j];
		float h = seconds - keyframe.timestamp();
		float k = j != i ? Mth.clamp(h / (keyframe2.timestamp() - keyframe.timestamp()), 0.0f, 1.0f) : 0.0f;
		keyframe2.interpolation().apply(lerpTarget, k, keyframes, i, j, animSpeed);
		return lerpTarget;
	}
	
	
	private void evaluateQueries(@Nullable AnimMolangVariables animVariables, float seconds) {
		if (animVariables != null) 	AnimMolangQuery.instance.fillContext(animVariables, seconds);
		else						AnimMolangQuery.instance.reset(seconds);
		queries.forEach(KeyframeQuery::evaluate);
	}
	

	public static class TimelineKeys {
		public static final String BARRAGE = "barrage";
	}


	/**
	 * Clip playback clock. 1.16 played some player clips through a KosmX SpeedModifier;
	 * the clip keeps its 1.16 keyframe times and sets the speed with a timeline key.
	 * No client classes here, so server gametests can run it.
	 */
	public static final class ClipClock {
		/** Timeline key for the playback speed, e.g. "0": "anim_speed = 1.75". */
		public static final String SPEED_KEY = "anim_speed";
		/**
		 * Timeline key of a loop section ("loopBack" to the clip's end) that plays forwards and then back,
		 * e.g. "0": ["loopBack = 0.1", "loop_ping_pong = 1"]: 1.16 KosmXPlayerBarrageAnim.
		 */
		public static final String PING_PONG_KEY = "loop_ping_pong";

		public final float speed;
		public final float lengthInSeconds;
		public final OptionalFloat loopBackTo;
		public final boolean pingPong;

		public ClipClock(float speed, float lengthInSeconds, OptionalFloat loopBackTo) {
			this(speed, lengthInSeconds, loopBackTo, false);
		}

		public ClipClock(float speed, float lengthInSeconds, OptionalFloat loopBackTo, boolean pingPong) {
			this.speed = speed > 0 ? speed : 1;
			this.lengthInSeconds = lengthInSeconds;
			this.loopBackTo = loopBackTo;
			this.pingPong = pingPong && loopBackTo.isPresent();
		}

		public static ClipClock of(float lengthInSeconds, OptionalFloat loopBackTo, @Nullable AnimInstructionTimelines timelines) {
			// no key -> 0 -> speed 1
			float speed = timelines != null ? (float) timelines.getNumericTimelineVal(SPEED_KEY, 0) : 1;
			boolean pingPong = timelines != null && timelines.getNumericTimelineVal(PING_PONG_KEY, 0) != 0;
			return new ClipClock(speed, lengthInSeconds, loopBackTo, pingPong);
		}

		/** Clip seconds played after this many ticks, without looping. */
		public float elapsed(float ticks) {
			return ticks * speed / 20f;
		}

		/** Clip seconds shown after this many ticks; looping clips wrap in clip seconds. */
		public float seconds(float ticks) {
			if (pingPong) {
				return pingPongTick(ticks * speed) / 20f;
			}
			float time = elapsed(ticks);
			if (loopBackTo.isPresent()) {
				float loopBack = loopBackTo.getAsFloat();
				if (time > lengthInSeconds) {
					float loopLen = lengthInSeconds - loopBack;
					time = (time - loopBack) % loopLen + loopBack;
				}
			}
			return time;
		}

		/**
		 * 1.16 KosmXPlayerBarrageAnim.tick and getPlayerAnimatorLoopTick: after the lead-in the loop section runs
		 * forwards with partial ticks, then back in whole-tick steps (ticks 2+pt, 3+pt, 4, 3, 2 for a 2 to 4 section).
		 */
		private float pingPongTick(float clipTicks) {
			int returnTick = Math.round(loopBackTo.getAsFloat() * 20);
			int endTick = Math.round(lengthInSeconds * 20);
			int tick = (int) Math.floor(clipTicks);
			float partialTick = clipTicks - tick;
			if (tick > returnTick) {
				tick = returnTick + (tick - returnTick) % Math.max((endTick - returnTick) * 2 + 1, 1);
			}
			return tick >= endTick ? endTick * 2 - tick : tick + partialTick;
		}

		/**
		 * Clip seconds of a barrage afterimage arm this far through its swing (0 to 1): across the loop section,
		 * the right arm from its end (1.16 KosmXPlayerBarrageAnim.getBarrageEffectLoopingTick).
		 */
		public float afterimageSeconds(float swingCompletion, boolean rightArm) {
			float from = loopBackTo.isPresent() ? loopBackTo.getAsFloat() : 0;
			if (rightArm) {
				swingCompletion = 1 - swingCompletion;
			}
			return from + (lengthInSeconds - from) * swingCompletion;
		}
	}
	
	
	public static class Builder {
		protected float length;
		protected final Map<String, List<IAnimationChannel>> animationByBone = Maps.newHashMap();
		protected OptionalFloat loopBackTo = OptionalFloat.empty();
		protected final AnimInstructionTimelines instructions = new AnimInstructionTimelines();
		protected FloatList coolPoses;
		
		@Nullable public HumanoidArm mirrorDefaultSide = null;
		public float mirrorStart = 0;
		public float mirrorEnd;
		
		public Builder(float lengthInSeconds) {
			this.length = lengthInSeconds;
			this.mirrorEnd = lengthInSeconds;
		}

		public RotpAnimDefinition.Builder looping() {
			return looping(0);
		}

		public RotpAnimDefinition.Builder looping(float loopBackToSec) {
			this.loopBackTo = OptionalFloat.of(loopBackToSec);
			return this;
		}

		public RotpAnimDefinition.Builder addAnimation(String bone, IAnimationChannel animationChannel) {
			this.animationByBone.computeIfAbsent(bone, p_329694_ -> new ArrayList<>()).add(animationChannel);
			return this;
		}
		
		public RotpAnimDefinition.Builder addActionPhaseKeyframe(AnimActionPhase value, float time) {
			if (instructions.phases == null) {
				instructions.phases = new AnimObjTimeline<>();
			}
			instructions.phases.add(time, value);
			return this;
		}
		
		public RotpAnimDefinition.Builder addFieldValueKeyframe(String field, String value, float time) {
			if (instructions.stringVals == null) {
				instructions.stringVals = new HashMap<>();
			}
			AnimObjTimeline<String> timeline = instructions.stringVals.computeIfAbsent(field, __ -> new AnimObjTimeline<>());
			timeline.add(time, value);
			return this;
		}
		
		public RotpAnimDefinition.Builder addCoolPoseTimestamp(float time) {
			if (coolPoses == null) {
				coolPoses = new FloatArrayList();
			}
			coolPoses.add(time);
			return this;
		}
		
		public RotpAnimDefinition build() {
			instructions.onFinishedParsing();
			RotpAnimDefinition anim = new RotpAnimDefinition(length, loopBackTo, animationByBone, instructions, null);
			
			anim.initStaticPoses(this.coolPoses);
			
			if (mirrorDefaultSide != null) {
				anim.animationMirror = new AnimationMirror(mirrorDefaultSide, mirrorStart, mirrorEnd);
			}
			
			return anim;
		}
	}
	
	
	public static class AnimWithId {
		public static AnimWithId instance = new AnimWithId();
		
		public ActionAnimIdentifier animId;
		public RotpAnimDefinition anim;
		
		public static AnimWithId with(ActionAnimIdentifier animId, RotpAnimDefinition anim) {
			instance.animId = animId;
			instance.anim = anim;
			return instance;
		}
		
		private AnimWithId() {}
	}
	
}
