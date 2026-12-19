package rotp.core.client.entityanim.barrage;

import org.joml.Vector3f;

import rotp.core.config.client.BarrageAfterimageStyle;

/**
 * The parts of a two-handed barrage afterimage that the afterimage style changes, as plain math. A swing runs from 0 to its
 * end; its amount rises from 0 to 1 at the middle and falls back to 0.
 */
public final class AfterimageStyleMath {
	/** Opacity of an afterimage at the height of its swing, in both styles. */
	public static final float PEAK_ALPHA = 0.75F;
	/** How far past its offset's own direction the official style rolls an arm, at the height of the swing. */
	public static final float CONE_ROLL_SCALE = 1.25F;
	private static final float HALF_PI = (float) (Math.PI / 2);

	private AfterimageStyleMath() {}

	/** 0 at the swing's start and end, 1 at its middle. */
	public static float swingAmount(float loopCompletion) {
		return loopCompletion < 0.5F ? loopCompletion * 2 : (1 - loopCompletion) * 2;
	}

	public static float alpha(BarrageAfterimageStyle style, float swingAmount) {
		return style == BarrageAfterimageStyle.OFFICIAL ? PEAK_ALPHA * clamp01(swingAmount) : PEAK_ALPHA;
	}

	/**
	 * The roll that points an arm along its swing's offset from the shoulder (up and to the side, in model units), in
	 * radians in [-PI, PI); 0 when the barrage has no spread.
	 */
	public static float offsetRoll(double upOffset, double sideOffset, double maxOffset) {
		if (maxOffset == 0) {
			return 0;
		}
		return wrap((float) (Math.PI / 2 - Math.atan2(upOffset, sideOffset)));
	}

	/** The extra roll the style adds at the height of the swing (0 for the classic style). */
	public static float coneRoll(BarrageAfterimageStyle style, float offsetRoll) {
		return style == BarrageAfterimageStyle.OFFICIAL ? offsetRoll * CONE_ROLL_SCALE : 0;
	}

	/** How far the style closes an arm toward the punch line: the swing's amount with the official style, none with the classic. */
	public static float convergence(BarrageAfterimageStyle style, float swingAmount) {
		return style == BarrageAfterimageStyle.OFFICIAL ? swingAmount : 0;
	}

	/**
	 * Closes an arm's angles (x, y, z in radians, before the look's pitch is applied) toward the punch line: with the official
	 * style the arm points straight ahead (x toward -PI/2, y toward 0) and rolls by its cone roll, in proportion to the swing.
	 * The classic style leaves the angles as they are.
	 */
	public static void converge(BarrageAfterimageStyle style, Vector3f angles, float swingAmount, float offsetRoll) {
		if (style != BarrageAfterimageStyle.OFFICIAL) {
			return;
		}
		float t = clamp01(swingAmount);
		angles.x = lerp(t, angles.x, -HALF_PI);
		angles.y = lerp(t, angles.y, 0);
		angles.z = lerp(t, angles.z, angles.z + coneRoll(style, offsetRoll));
	}

	private static float lerp(float t, float from, float to) {
		return from + t * (to - from);
	}

	private static float clamp01(float value) {
		return value < 0 ? 0 : value > 1 ? 1 : value;
	}

	private static float wrap(float angle) {
		float twoPi = (float) (Math.PI * 2);
		float wrapped = angle % twoPi;
		if (wrapped >= Math.PI) {
			wrapped -= twoPi;
		}
		else if (wrapped < -Math.PI) {
			wrapped += twoPi;
		}
		return wrapped;
	}
}
