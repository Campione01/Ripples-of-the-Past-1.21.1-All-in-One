package rotp.core.client.entityanim;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

import net.minecraft.resources.ResourceLocation;

/**
 * The core's side of an add-on's clip on a Stand ({@code AddonStandAnimations}): which clip a request names, the pose it
 * gives, and the Stand's own pose state kept as the Stand's own pose would have left it, so nothing of the add-on's frames
 * leaks into the native poses once it lets go. No client classes, so the smoke tests run it.
 */
final class AddonStandOverride {
	/** At most this many distinct missing clips are reported; any further ones are passed over in silence. */
	static final int MAX_MISSING_REPORTS = 64;
	private static final int MAX_REPORTED_NAME = 80;
	private static final Set<String> REPORTED_MISSING = new HashSet<>();

	/** A request this client can play: the clip it names and where in it the Stand is. */
	record Playable(StandAnimationState state, RotpAnimDefinition anim) {}

	private AddonStandOverride() {}

	/**
	 * The selector a clip name stands for, as the core reads its own clip names: a trailing number picks that variant (1
	 * the first), no number the first. Null for a number of 0 or past the int range, or a name that is all digits. Not
	 * interned: add-on names are not kept by the core.
	 */
	@Nullable
	static ActionAnimIdentifier selector(String animation) {
		int digits = animation.length();
		while (digits > 0 && Character.isDigit(animation.charAt(digits - 1))) {
			digits--;
		}
		if (digits == animation.length()) {
			return new ActionAnimIdentifier(animation, 0, false);
		}
		if (digits == 0) {
			return null;
		}
		int number;
		try {
			number = Integer.parseInt(animation.substring(digits));
		}
		catch (NumberFormatException overflow) {
			return null;
		}
		return number >= 1 ? new ActionAnimIdentifier(animation.substring(0, digits), number - 1, false) : null;
	}

	/** The clip a request names in its set, the arms-only one first for an arms-only Stand; null if there is none. */
	@Nullable
	static RotpAnimDefinition clip(@Nullable AnimationSet animationSet, String animation, boolean armsOnly) {
		ActionAnimIdentifier selector = animationSet != null ? selector(animation) : null;
		return selector != null ? animationSet.getNamedAnim(selector, armsOnly) : null;
	}

	/** {@link #clip} for a provider's request, reporting a missing one once (and only so many). */
	@Nullable
	static Playable playable(@Nullable AnimationLoader loader, StandAnimationState state, boolean armsOnly) {
		AnimationSet animationSet = loader != null ? loader.getAnimSet(state.animationSet()) : null;
		RotpAnimDefinition anim = clip(animationSet, state.animation(), armsOnly);
		if (anim == null) {
			reportMissing(state.animationSet(), state.animation());
			return null;
		}
		return new Playable(state, anim);
	}

	/** True when this report was logged now. */
	static boolean reportMissing(ResourceLocation animationSet, String animation) {
		String name = animation.length() > MAX_REPORTED_NAME ? animation.substring(0, MAX_REPORTED_NAME) + "..." : animation;
		synchronized (REPORTED_MISSING) {
			if (REPORTED_MISSING.size() >= MAX_MISSING_REPORTS || !REPORTED_MISSING.add(animationSet + "#" + name)) {
				return false;
			}
		}
		JojoMod.getLogger().warn("Addon Stand clip {} is missing from animation set {}, or selects no clip there; the next "
				+ "provider's clip or the Stand's own pose is drawn", name, animationSet);
		return true;
	}

	static int missingReports() {
		synchronized (REPORTED_MISSING) {
			return REPORTED_MISSING.size();
		}
	}

	/**
	 * The clip's pose at its time. An arms-only Stand keeps only its trunk's turn, as the native clips do (ArmsOnlyTrunk),
	 * so a full-body clip does not carry the floating arms off their shoulders. No motion tilt: the clip is the whole pose.
	 * A skin's head_chest_limit still applies, as on the native clips.
	 */
	static AnimFramePose pose(RotpAnimDefinition anim, @Nullable AnimMolangVariables molangVariables, float timeInTicks,
			boolean armsOnly, @Nullable Float headChestLimit) {
		AnimFramePose pose = anim.calcAnimPose(molangVariables, null, anim.getAnimTime(timeInTicks), 1);
		if (armsOnly) {
			for (String trunkBone : ArmsOnlyTrunk.BONES) {
				AnimFramePose.ModelPartFrame trunk = pose.getIfPresent(trunkBone);
				if (trunk != null) {
					ArmsOnlyTrunk.keepOnlyTheTurn(trunk.positionOffset, trunk.rotationOffset);
				}
			}
		}
		StandHeadChestLimit.applyIfLimited(pose, headChestLimit);
		return pose;
	}

	/**
	 * The Stand has no native frame under an add-on's clip: a punch chained now finds none to blend from
	 * (LivingComponentAction saves the unmodified pose as the combo's previous punch), so it never starts from the
	 * add-on's arms after the add-on lets go.
	 */
	static void keepOutOfComboHistory(AnimatedEntity stand) {
		stand.jojo_ripples$setModelPose(AnimatedEntity.PoseType.UNMODIFIED, null);
	}

	/** The perform pose an action of its user left on the Stand (StandEntity#getPerformPose and #endPerformPose). */
	interface PerformPoseState<A> {
		/** The pose still to play; asking drops it once the Stand's own slot holds an action. */
		@Nullable
		A current();

		void end();
	}

	/** The native clip a perform pose would be drawn with, and the clip's time now. */
	record NativeClip(@Nullable RotpAnimDefinition anim, float seconds) {}

	/**
	 * Under an add-on's clip the Stand's own perform pose still ends as it would have on screen: once the Stand's own
	 * slot holds an action, when its skin has no clip for it, or once that clip's PERFORM section has played out
	 * (PreFrameEntityAnimCalc's native path). So a time stop's pose that is over cannot come back when the add-on lets go.
	 */
	static <A> void keepPerformPoseCurrent(PerformPoseState<A> state, Function<A, NativeClip> nativeClip) {
		A action = state.current();
		if (action == null) {
			return;
		}
		NativeClip clip = nativeClip.apply(action);
		RotpAnimDefinition anim = clip != null ? clip.anim() : null;
		if (anim == null || anim.instructionTimelines.phases == null || clip.seconds() >= anim.lengthInSeconds) {
			state.end();
		}
	}
}
