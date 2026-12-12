package rotp.core.client.entityanim.action;

import net.minecraft.util.Mth;
import rotp.core.powersystem.entityaction.ActionPhase;

/** Samples a clip against the action's clock without changing any action phase. */
public final class ActionAnimationTiming {
	private static final float BLEND_TICKS = 0.8F;
	private static final float STRIKE_CAP = 2F;
	private static final float RECOVERY_CAP = 2.25F;

	private ActionAnimationTiming() {}

	public static float fitPhase(ActionPhase phase, float start, float end, float lengthTicks, float completion) {
		float cap = switch (phase) {
			case WINDUP, PERFORM -> STRIKE_CAP;
			case RECOVERY -> RECOVERY_CAP;
			default -> Float.POSITIVE_INFINITY;
		};
		float playableSeconds = lengthTicks * cap / 20F;
		if (lengthTicks > 0 && playableSeconds < end - start) {
			float elapsed = Mth.clamp(completion, 0F, 1F) * playableSeconds;
			// Windup must still reach the impact key when the server enters PERFORM.
			return phase == ActionPhase.WINDUP ? end - playableSeconds + elapsed : start + elapsed;
		}
		return Mth.lerp(completion, start, end);
	}

	public static float loopPhase(float phaseTicks, float clipSpeed, float start, float end, float loopBack, boolean visualWindup) {
		float windupTicks = visualWindup ? start * 20F / STRIKE_CAP : 0F;
		if (visualWindup && phaseTicks < windupTicks) {
			return Math.max(phaseTicks, 0F) * STRIKE_CAP / 20F;
		}
		float seconds = (phaseTicks - windupTicks) * clipSpeed / 20F;
		float loopLength = end - loopBack;
		if (loopBack <= start) {
			return start + seconds % loopLength;
		}
		if (seconds < end - start) {
			return start + seconds;
		}
		return loopBack + (seconds - (loopBack - start)) % loopLength;
	}

	public static float recoveryIdleBlend(float clipSeconds, float lengthTicks, float completion) {
		if (lengthTicks > 0 && lengthTicks * RECOVERY_CAP / 20F < clipSeconds) {
			return Mth.clamp(1F - lengthTicks * (1F - completion) / BLEND_TICKS, 0F, 1F);
		}
		return 0F;
	}

	public static float skippedWindupBlend(ActionPhase phase, float phaseTick) {
		return phase == ActionPhase.PERFORM ? Mth.clamp(phaseTick / BLEND_TICKS, 0F, 1F) : 1F;
	}
}
