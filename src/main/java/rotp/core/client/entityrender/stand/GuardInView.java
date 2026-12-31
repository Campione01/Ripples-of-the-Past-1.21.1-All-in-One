package rotp.core.client.entityrender.stand;

import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.util.Mth;

/**
 * How a guard of the arms' mode is brought into its user's own view (agy, R778 #873: the arms are all there is to see of it,
 * so every one of them shows clearly and leaves the crosshair free). Some Stands' arms are too short or too low to be seen
 * there, others cross before the eyes: both arms turn together about their shoulders, up until a forearm is seen or down off
 * the crosshair, by where the clip leaves them. A guard that is seen and leaves the crosshair free stays as it is.
 */
public final class GuardInView {
	/** The lower edge of the view at vanilla's usual field of view of 70 degrees, as height over distance. */
	private static final float LOWER_EDGE = -Mth.sin(35 * Mth.DEG_TO_RAD) / Mth.cos(35 * Mth.DEG_TO_RAD);
	/** A forearm is seen when it reaches half way from there to the crosshair. */
	public static final float SEEN = LOWER_EDGE / 2;
	/** Vanilla's crosshair, 15 pixels wide, at the largest GUI scale, where a screen is at least 240 of them high. */
	public static final float CROSSHAIR = -LOWER_EDGE * 15 / 240;
	private static final float NEAR_PLANE = 0.05F;
	/** Beside what a clip that does not follow the look needs to do so. */
	private static final int MOST_DEGREES = 60;
	private static final int REFINEMENTS = 6;
	private static final float STEP_DOWN_BLOCKS = 0.02F;
	private static final int MOST_STEPS_DOWN = 50;

	private final ArmsModePlace place;
	private final List<Arm> arms;
	private final Vector3f corner = new Vector3f();
	private float lowered;

	private GuardInView(ArmsModePlace place, List<Arm> arms) {
		this.place = place;
		this.arms = arms;
	}

	/**
	 * In pixels of the model.
	 *
	 * @param forearm the corners of its largest box, null for an arm that is not drawn
	 * @param boxes the corners of everything drawn of the arm, eight each: a corner's bits say on which side of x, y and z it is
	 */
	public record Arm(Vector3f joint, @Nullable Vector3f[] forearm, List<Vector3f[]> boxes) {}

	/** What is done to both arms: turned up by so many degrees, then moved up in the view by so many blocks. */
	public record Fit(float degreesUp, float blocksUp) {
		public static final Fit NONE = new Fit(0, 0);
	}

	public static Fit of(ArmsModePlace place, List<Arm> arms) {
		return new GuardInView(place, arms).fit();
	}

	/** Whether something of the arms shows at the crosshair. */
	public static boolean onCrosshair(ArmsModePlace place, List<Arm> arms) {
		return new GuardInView(place, arms).onCrosshair(0);
	}

	private Fit fit() {
		int most = MOST_DEGREES + Mth.ceil(Math.abs(place.lookXRot()));
		if (onCrosshair(0)) {
			return offTheCrosshair(most);
		}
		if (missing(0) <= 0) {
			return Fit.NONE;
		}
		for (int degrees = 1; degrees <= most; degrees++) {
			if (onCrosshair(degrees)) {
				// the free crosshair goes before
				return new Fit(degrees - 1, 0);
			}
			if (missing(degrees) <= 0) {
				float seen = degrees;
				float unseen = degrees - 1;
				for (int i = 0; i < REFINEMENTS; i++) {
					float middle = (seen + unseen) / 2;
					if (missing(middle) <= 0) seen = middle;
					else unseen = middle;
				}
				return new Fit(seen, 0);
			}
		}
		// arms too short to be seen however they turn
		float missing = missing(most);
		return Float.isInfinite(missing) ? Fit.NONE : new Fit(most, missing);
	}

	private Fit offTheCrosshair(int most) {
		for (int degrees = 1; degrees <= most; degrees++) {
			if (!onCrosshair(-degrees)) {
				float free = degrees;
				float covered = degrees - 1;
				for (int i = 0; i < REFINEMENTS; i++) {
					float middle = (free + covered) / 2;
					if (onCrosshair(-middle)) covered = middle;
					else free = middle;
				}
				return new Fit(-free, 0);
			}
		}
		// an arm so near the eye that no turn takes it off
		for (int step = 1; step <= MOST_STEPS_DOWN; step++) {
			lowered = step * STEP_DOWN_BLOCKS;
			if (!onCrosshair(0)) {
				return new Fit(0, -lowered);
			}
		}
		return Fit.NONE;
	}

	/** How far below {@link #SEEN} the highest corner of the forearms lies, in blocks; infinite with none before the eye. */
	private float missing(float degreesUp) {
		float least = Float.POSITIVE_INFINITY;
		for (Arm arm : arms) {
			if (arm.forearm == null) continue;
			for (Vector3f at : arm.forearm) {
				see(at, arm.joint, degreesUp, corner);
				if (corner.z > NEAR_PLANE) {
					least = Math.min(least, SEEN * corner.z - corner.y);
				}
			}
		}
		return least;
	}

	private boolean onCrosshair(float degreesUp) {
		Vector3f[] box = new Vector3f[8];
		for (int i = 0; i < box.length; i++) box[i] = new Vector3f();
		for (Arm arm : arms) {
			for (Vector3f[] at : arm.boxes) {
				for (int i = 0; i < box.length; i++) see(at[i], arm.joint, degreesUp, box[i]);
				for (int side = -1; side <= 1; side++) {
					if (covers(box, side * CROSSHAIR)) return true;
				}
			}
		}
		return false;
	}

	/** Whether the box shows at the crosshair's height on the upright line so far beside it. */
	private static boolean covers(Vector3f[] box, float beside) {
		// where the box's edges cross that upright plane: six points at most
		float[] height = new float[6];
		float[] ahead = new float[6];
		int points = 0;
		for (int from = 0; from < box.length; from++) {
			for (int axis = 1; axis < box.length; axis <<= 1) {
				int to = from ^ axis;
				if (to < from) continue;
				float a = box[from].x - beside * box[from].z;
				float b = box[to].x - beside * box[to].z;
				if (a > 0 == b > 0 || points == height.length) continue;
				float share = a / (a - b);
				height[points] = Mth.lerp(share, box[from].y, box[to].y);
				ahead[points++] = Mth.lerp(share, box[from].z, box[to].z);
			}
		}
		float lowest = Float.POSITIVE_INFINITY;
		float highest = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < points; i++) {
			if (ahead[i] <= NEAR_PLANE) continue;
			lowest = Math.min(lowest, height[i] / ahead[i]);
			highest = Math.max(highest, height[i] / ahead[i]);
			for (int behind = 0; behind < points; behind++) {
				if (ahead[behind] > NEAR_PLANE) continue;
				// the box goes on past the eye: as far as it is seen
				float share = (ahead[i] - NEAR_PLANE) / (ahead[i] - ahead[behind]);
				float edge = Mth.lerp(share, height[i], height[behind]) / NEAR_PLANE;
				lowest = Math.min(lowest, edge);
				highest = Math.max(highest, edge);
			}
		}
		return highest > -CROSSHAIR && lowest < CROSSHAIR;
	}

	/** A corner as its user sees it once the arm is turned up about its joint, and {@link #lowered}. */
	private void see(Vector3f at, Vector3f joint, float degreesUp, Vector3f dest) {
		dest.set(at).sub(joint).rotateX(-degreesUp * Mth.DEG_TO_RAD).add(joint);
		place.inView(dest, dest);
		dest.y -= lowered;
	}
}
