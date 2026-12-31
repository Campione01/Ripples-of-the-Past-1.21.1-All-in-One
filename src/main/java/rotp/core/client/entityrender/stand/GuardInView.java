package rotp.core.client.entityrender.stand;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.client.entityanim.barrage.AfterimageArm;

import net.minecraft.util.Mth;

/**
 * How a guard of the arms' mode is brought into its user's own view (R778 #873: the arms are all there is to see of it,
 * so every one of them shows clearly and leaves the crosshair free). Some Stands' arms are too short or too low to be seen
 * there: both turn about their shoulders towards a spot low in their half of the view, only as far as it takes until a
 * forearm is seen. Others cross before the eyes: both sink off the crosshair. A guard that is seen and leaves the crosshair
 * free stays as it is. The arms that rest from a barrage are looked at in the same way: the user's own hand is not back yet,
 * and with neither the view would be empty for some ticks. A Stand whose hands would hide the sky keeps its guard under the
 * crosshair's height altogether ({@link ArmsModePlace#staysLow}).
 */
public final class GuardInView {
	/** The lower edge of the view at vanilla's usual field of view of 70 degrees, as height over distance. */
	private static final float LOWER_EDGE = -Mth.sin(35 * Mth.DEG_TO_RAD) / Mth.cos(35 * Mth.DEG_TO_RAD);
	/** A forearm is seen when it reaches half way from there to the crosshair. */
	public static final float SEEN = LOWER_EDGE / 2;
	/** What reaches no higher than this only looks over the lower edge. */
	private static final float INSIDE = LOWER_EDGE * 0.8F;
	/** And no further to a side than the view is high, whatever the window's shape: at its edges an arm is easily missed. */
	public static final float SIDE = -LOWER_EDGE;
	/** Vanilla's crosshair, 15 pixels wide, at the largest GUI scale, where a screen is at least 240 of them high. */
	public static final float CROSSHAIR = -LOWER_EDGE * 15 / 240;
	/** Half as wide as a view of 16 by 9, and as the middle third of one. */
	private static final float WIDE = SIDE * 16 / 9;
	private static final float MIDDLE_THIRD = WIDE / 3;
	private static final float NEAR_PLANE = 0.05F;
	/** The middle of a forearm comes no nearer to the eye than this. */
	private static final float NEAREST_BLOCKS = 0.3F;
	/** Beside what a clip that does not follow the look needs to do so. */
	private static final int MOST_DEGREES_DOWN = 60;
	private static final int STEPS = 16;
	private static final int REFINEMENTS = 6;
	private static final float STEP_DOWN_BLOCKS = 0.02F;
	private static final int MOST_STEPS_DOWN = 50;
	private static final float MOST_BLOCKS = STEP_DOWN_BLOCKS * MOST_STEPS_DOWN;
	private static final float WHOLLY_OFF_THE_BAR_DEGREES = 20;
	/** The further to the left, the higher the part of an arm that comes under the bar, and the further down it has to go. */
	private static final float LEFT_FOR_EACH_STEP_DOWN = 0.5F;
	/** Of those blocks, down to a thousandth of one. */
	private static final int HALVINGS = 10;

	private final ArmsModePlace place;
	private final List<Arm> arms;
	private final Vector3f step = new Vector3f();
	/** What {@link #see} does to each arm now. */
	private final Quaternionf[] turns;
	private final Vector3f[] shifts;

	private GuardInView(ArmsModePlace place, List<Arm> arms) {
		this.place = place;
		this.arms = arms;
		turns = new Quaternionf[arms.size()];
		shifts = new Vector3f[arms.size()];
		for (int i = 0; i < turns.length; i++) {
			turns[i] = new Quaternionf();
			shifts[i] = new Vector3f();
		}
	}

	/**
	 * In pixels of the model.
	 *
	 * @param forearm the corners of its largest box, null for an arm that is not drawn
	 * @param boxes the corners of everything drawn of the arm, eight each: a corner's bits say on which side of x, y and z it is
	 */
	public record Arm(Vector3f joint, @Nullable Vector3f[] forearm, List<Vector3f[]> boxes) {}

	/** What is done to an arm: turned about its joint and then moved, in the model's axes and pixels. */
	public record Move(Quaternionf turn, Vector3f shift) {
		/** Degrees and pixels, for a log. */
		@Override
		public String toString() {
			return Math.round(turn.angle() * Mth.RAD_TO_DEG) + " degrees, " + Math.round(shift.length() * 10) / 10F + " px";
		}
	}

	/** One for each arm, in their order; empty when the guard is seen as it is. */
	public static List<Move> of(ArmsModePlace place, List<Arm> arms) {
		GuardInView view = new GuardInView(place, arms);
		return view.fit() ? view.moves() : List.of();
	}

	/**
	 * Before {@link #of}: the arms of a guard whose clip leaves them as they are wherever the user looks go up and down with the
	 * look, as vanilla's own hands do, so that a guard looks the same at every angle (R778 #959). Left where they were, they
	 * came up through the crosshair as the look went down, and the fit had them jump from below it to above.
	 *
	 * @return one for each arm, in their order; empty for a guard whose clip follows the look, and for one that stays low
	 */
	public static List<Move> withTheLook(ArmsModePlace place, List<Arm> arms) {
		if (!place.guard() || !place.needsLook() || place.staysLow()) {
			return List.of();
		}
		ArmsModePlace level = place.lookingLevel();
		List<Move> moves = new ArrayList<>(arms.size());
		for (Arm arm : arms) {
			// each point to where it is seen in a level view, so the whole arm about the eye
			Vector3f joint = place.fromView(level.inView(arm.joint, new Vector3f()));
			moves.add(new Move(new Quaternionf().rotationX(place.lookXRot() * Mth.DEG_TO_RAD), joint.sub(arm.joint)));
		}
		return moves;
	}

	/** Does {@link #withTheLook} to the arms at their place. @return them as they are drawn then */
	public static List<Arm> turnedWithTheLook(ArmsModePlace place, List<AfterimageArm> arms) {
		List<Arm> drawn = arms.stream().map(AfterimageArm::drawn).toList();
		List<Move> moves = withTheLook(place, drawn);
		if (moves.isEmpty()) {
			return drawn;
		}
		for (int i = 0; i < moves.size(); i++) arms.get(i).bringIntoView(moves.get(i), 1);
		return arms.stream().map(AfterimageArm::drawn).toList();
	}

	/**
	 * {@link #of} for arms that strike: only what is not seen of them is brought into the view, the crosshair is theirs. While
	 * the user looks up they leave the skill bar's ground as well.
	 *
	 * @param haveStruck their windup is over; before it nothing has to be seen of them yet
	 * @param skillBar what lies behind each of the bar's rows, empty without one
	 */
	public static List<Move> ofBlow(ArmsModePlace place, List<Arm> arms, boolean haveStruck, List<Part> skillBar) {
		GuardInView view = new GuardInView(place, arms);
		view.mayCoverCrosshair = true;
		view.skillBar = skillBar;
		boolean shows = false;
		for (int i = 0; i < arms.size(); i++) shows |= view.reaches(i, IN_THE_PICTURE);
		boolean moved = haveStruck && !shows && view.towardsTheirSpots();
		moved |= view.offTheSkillBar();
		return moved ? view.moves() : List.of();
	}

	private boolean mayCoverCrosshair;
	private List<Part> skillBar = List.of();

	/**
	 * Each arm before the skill bar moves down and to the left in the view, as large as it is, until the bar's ground is free
	 * (R778 #959); less to the left, or to the right, where it would not be seen any more, and not at all where a bar fills so
	 * much of a small screen that no way is left. The whole of it from {@link #WHOLLY_OFF_THE_BAR_DEGREES} up; level and below,
	 * blows stay as they are.
	 */
	private boolean offTheSkillBar() {
		float share = Mth.clamp(-place.lookXRot() / WHOLLY_OFF_THE_BAR_DEGREES, 0, 1);
		if (share == 0) return false;
		boolean moved = false;
		for (int i = 0; i < turns.length; i++) {
			if (!isBeforeTheSkillBar(i)) continue;
			Vector3f fitted = new Vector3f(shifts[i]);
			float left = LEFT_FOR_EACH_STEP_DOWN;
			while (left >= -1 && !offTheSkillBar(i, left, fitted)) left -= LEFT_FOR_EACH_STEP_DOWN;
			if (left < -1) {
				shifts[i].set(fitted);
				continue;
			}
			if (left < LEFT_FOR_EACH_STEP_DOWN) {
				float unseen = left + LEFT_FOR_EACH_STEP_DOWN;
				for (int k = 0; k < REFINEMENTS; k++) {
					float middle = (left + unseen) / 2;
					if (offTheSkillBar(i, middle, fitted)) left = middle;
					else unseen = middle;
				}
				offTheSkillBar(i, left, fitted);
			}
			shifts[i].sub(fitted).mul(share).add(fitted);
			moved = true;
		}
		return moved;
	}

	/** Moves that arm from where it was fitted, so much to the left for each step down. @return whether it is seen beside the bar then */
	private boolean offTheSkillBar(int arm, float left, Vector3f fitted) {
		float covers = 0;
		float clear = MOST_BLOCKS;
		for (int k = 0; k < HALVINGS; k++) {
			float middle = (covers + clear) / 2;
			place.leftAndUpInView(left * middle, -middle, shifts[arm]).add(fitted);
			if (isBeforeTheSkillBar(arm)) covers = middle;
			else clear = middle;
		}
		place.leftAndUpInView(left * clear, -clear, shifts[arm]).add(fitted);
		return !isBeforeTheSkillBar(arm) && reaches(arm, SEEN, SIDE) && largestFaceInThePicture(arm) >= SLIVER;
	}

	/** As a share of the {@link #PICTURE}. */
	private float largestFaceInThePicture(int arm) {
		float largest = 0;
		Vector3f[] box = newBox();
		for (Vector3f[] at : arms.get(arm).boxes) {
			see(at, arm, box);
			if (outside(box, PICTURE)) continue;
			for (int[] face : FACES) {
				List<Vector3f> left = cut(box, face, PICTURE);
				float twice = 0;
				for (int i = 0; i < left.size(); i++) {
					Vector3f from = left.get(i);
					Vector3f to = left.get((i + 1) % left.size());
					twice += (from.x * to.y - to.x * from.y) / (from.z * to.z);
				}
				largest = Math.max(largest, Math.abs(twice) / 2);
			}
		}
		return largest / Mth.square(2 * SIDE);
	}

	private List<Move> moves() {
		List<Move> moves = new ArrayList<>(turns.length);
		for (int i = 0; i < turns.length; i++) {
			moves.add(new Move(turns[i], shifts[i]));
		}
		return moves;
	}

	/** Whether something of the arms shows at the crosshair. */
	public static boolean onCrosshair(ArmsModePlace place, List<Arm> arms) {
		return new GuardInView(place, arms).onCrosshair();
	}

	/** @return whether the arms are moved */
	private boolean fit() {
		if (place.guard() && place.staysLow()) {
			return underTheCrosshair();
		}
		if (onCrosshair()) {
			return offTheCrosshair();
		}
		return !isSeen() && towardsTheirSpots();
	}

	/**
	 * Each arm that reaches up to the crosshair moves down in the view until it does not, its pose as it is; where nothing of
	 * them is seen as they are, both move up until something is. No turn: looking down, the shoulders are too near to the eye.
	 */
	private boolean underTheCrosshair() {
		boolean moved = false;
		for (int i = 0; i < turns.length; i++) {
			if (!reaches(i, -CROSSHAIR, WIDE)) continue;
			moved = true;
			float over = 0;
			float under = MOST_BLOCKS;
			for (int k = 0; k < HALVINGS; k++) {
				float middle = (over + under) / 2;
				place.upInView(-middle, shifts[i]);
				if (reaches(i, -CROSSHAIR, WIDE)) over = middle;
				else under = middle;
			}
			place.upInView(-under, shifts[i]);
		}
		if (moved || anyReaches(SEEN, SIDE)) {
			return moved;
		}
		float unseen = 0;
		float seen = MOST_BLOCKS;
		for (int k = 0; k < HALVINGS; k++) {
			float middle = (unseen + seen) / 2;
			sink(0, -middle);
			// at the view's sides an arm may be as high as it may get before one is seen further in
			if (anyReaches(SEEN, SIDE) || anyReaches(-CROSSHAIR, WIDE)) seen = middle;
			else unseen = middle;
		}
		sink(0, -seen);
		return true;
	}

	private boolean anyReaches(float height, float side) {
		for (int i = 0; i < turns.length; i++) {
			if (reaches(i, height, side)) return true;
		}
		return false;
	}

	private boolean reaches(int arm, float height, float side) {
		return reaches(arm, new Part(height, NO_TOP, -side, side));
	}

	/** Higher than anything at the near plane that is of an arm. */
	private static final float NO_TOP = 1000;

	/** A part of the view, its edges over distance; to the left is positive, as in {@link ArmsModePlace#inView}. */
	public record Part(float bottom, float top, float right, float left) {
		/** What lies behind a box of the HUD, all in GUI pixels, x from the screen's left edge and y from its upper one. */
		public static Part behind(int left, int top, int right, int bottom, int screenWidth, int screenHeight) {
			float half = screenHeight / 2F;
			float middle = screenWidth / 2F;
			return new Part(LOWER_EDGE * (bottom / half - 1), LOWER_EDGE * (top / half - 1),
					-LOWER_EDGE * (middle - right) / half, -LOWER_EDGE * (middle - left) / half);
		}
	}

	private static final Part IN_THE_PICTURE = new Part(INSIDE, -LOWER_EDGE, -SIDE, SIDE);
	private static final Part PICTURE = new Part(LOWER_EDGE, -LOWER_EDGE, -SIDE, SIDE);
	/** A smaller share of the picture is no more than a sliver of an arm. */
	private static final float SLIVER = 0.01F;

	private boolean isBeforeTheSkillBar(int arm) {
		for (Part row : skillBar) {
			if (reaches(arm, row)) return true;
		}
		return false;
	}

	/**
	 * Whether something of the arm shows in that part of the view: some face of a box is left once it is cut along the part's
	 * edges, which has no end and so lies inside no box.
	 */
	private boolean reaches(int arm, Part part) {
		Vector3f[] box = newBox();
		for (Vector3f[] at : arms.get(arm).boxes) {
			see(at, arm, box);
			if (outside(box, part)) continue;
			for (int[] face : FACES) {
				if (!cut(box, face, part).isEmpty()) return true;
			}
		}
		return false;
	}

	/** What of that face lies in the part of the view, round its corners; empty for nothing. */
	private static List<Vector3f> cut(Vector3f[] box, int[] face, Part part) {
		List<Vector3f> left = new ArrayList<>(8);
		for (int corner : face) left.add(box[corner]);
		for (int edge = 0; edge < EDGES && !left.isEmpty(); edge++) left = cut(left, edge, part);
		return left;
	}

	/** Corners of a box's faces, round each. */
	private static final int[][] FACES = { { 0, 1, 3, 2 }, { 4, 5, 7, 6 }, { 0, 1, 5, 4 }, { 2, 3, 7, 6 }, { 0, 2, 6, 4 }, { 1, 3, 7, 5 } };
	private static final int EDGES = 5;

	/** How far inside that edge of the part of the view a point lies, negative outside. */
	private static float inside(Vector3f point, int edge, Part part) {
		return switch (edge) {
			case 4 -> part.top * point.z - point.y;
			case 0 -> point.y - part.bottom * point.z;
			case 1 -> point.z - NEAR_PLANE;
			case 2 -> part.left * point.z - point.x;
			default -> point.x - part.right * point.z;
		};
	}

	private static boolean outside(Vector3f[] box, Part part) {
		for (int edge = 0; edge < EDGES; edge++) {
			boolean any = false;
			for (Vector3f corner : box) any |= inside(corner, edge, part) > 0;
			if (!any) return true;
		}
		return false;
	}

	private static List<Vector3f> cut(List<Vector3f> polygon, int edge, Part part) {
		List<Vector3f> left = new ArrayList<>(polygon.size() + 1);
		Vector3f from = polygon.get(polygon.size() - 1);
		float fromInside = inside(from, edge, part);
		for (Vector3f to : polygon) {
			float toInside = inside(to, edge, part);
			if (fromInside > 0 != toInside > 0) {
				left.add(new Vector3f(from).lerp(to, fromInside / (fromInside - toInside)));
			}
			if (toInside > 0) left.add(to);
			from = to;
			fromInside = toInside;
		}
		return left;
	}

	private boolean towardsTheirSpots() {
		// half way to the side; long arms would reach from there across the crosshair
		for (int quarters = 2; quarters <= 4; quarters++) {
			if (towardsTheirSpots(SIDE * quarters / 4)) {
				return true;
			}
		}
		return false;
	}

	private boolean towardsTheirSpots(float beside) {
		Quaternionf[] whole = new Quaternionf[turns.length];
		Vector3f[] wholeShift = new Vector3f[turns.length];
		for (int i = 0; i < turns.length; i++) {
			whole[i] = new Quaternionf();
			wholeShift[i] = new Vector3f();
			if (arms.get(i).forearm != null) {
				toItsSpot(arms.get(i), beside, whole[i], wholeShift[i]);
			}
		}
		for (int at = 1; at <= STEPS; at++) {
			goTowards(whole, wholeShift, (float) at / STEPS);
			if (!isWellSeen()) continue;
			float enough = (float) at / STEPS;
			float tooLittle = (float) (at - 1) / STEPS;
			for (int i = 0; i < REFINEMENTS; i++) {
				float middle = (enough + tooLittle) / 2;
				goTowards(whole, wholeShift, middle);
				if (isWellSeen()) enough = middle;
				else tooLittle = middle;
			}
			goTowards(whole, wholeShift, enough);
			return true;
		}
		return false;
	}

	/**
	 * Seen, and off the crosshair. Looking down, a turn can bring the end of an arm right before the eye (Guanggun's, R778):
	 * nothing of it may stand above the crosshair in the view's middle then.
	 */
	private boolean isWellSeen() {
		return isSeen() && (mayCoverCrosshair || !onCrosshair()) && !(place.lookXRot() > 0 && anyReaches(CROSSHAIR, MIDDLE_THIRD));
	}

	private void goTowards(Quaternionf[] whole, Vector3f[] wholeShift, float share) {
		for (int i = 0; i < turns.length; i++) {
			turns[i].identity().slerp(whole[i], share);
			shifts[i].set(wholeShift[i]).mul(share);
		}
	}

	/**
	 * The turn that brings the middle of the forearm onto the line from the eye to its spot, half way to the lower edge and so
	 * far beside the middle; an arm too short to reach that line far enough from the eye moves there as well.
	 */
	private void toItsSpot(Arm arm, float beside, Quaternionf turn, Vector3f shift) {
		Vector3f middle = new Vector3f();
		for (Vector3f corner : arm.forearm) middle.add(corner);
		Vector3f reach = middle.div(arm.forearm.length).sub(arm.joint);
		float length = reach.length();
		Vector3f eye = place.fromView(new Vector3f());
		// a model's x is to its left, a view's too (ArmsModePlace#inView)
		Vector3f line = place.fromView(new Vector3f(Math.signum(arm.joint.x) * beside, SEEN, 1)).sub(eye);
		// the further point of the line at that length from the joint
		Vector3f fromJoint = new Vector3f(eye).sub(arm.joint);
		float a = line.lengthSquared();
		float b = fromJoint.dot(line);
		float root = b * b - a * (fromJoint.lengthSquared() - length * length);
		float blocks = Math.max(root > 0 ? (-b + Mth.sqrt(root)) / a : 0, NEAREST_BLOCKS);
		Vector3f towards = fromJoint.fma(blocks, line);
		shift.set(towards).normalize(-length).add(towards);
		turn.rotationTo(reach, towards);
	}

	private boolean offTheCrosshair() {
		int most = MOST_DEGREES_DOWN + Mth.ceil(Math.abs(place.lookXRot()));
		for (int degrees = 1; degrees <= most; degrees++) {
			sink(degrees, 0);
			if (onCrosshair()) continue;
			float free = degrees;
			float covered = degrees - 1;
			for (int i = 0; i < REFINEMENTS; i++) {
				float middle = (free + covered) / 2;
				sink(middle, 0);
				if (onCrosshair()) covered = middle;
				else free = middle;
			}
			sink(free, 0);
			return true;
		}
		// an arm so near the eye that no turn takes it off
		for (int steps = 1; steps <= MOST_STEPS_DOWN; steps++) {
			sink(0, steps * STEP_DOWN_BLOCKS);
			if (!onCrosshair()) {
				return true;
			}
		}
		return false;
	}

	private void sink(float degrees, float blocks) {
		for (int i = 0; i < turns.length; i++) {
			turns[i].rotationX(degrees * Mth.DEG_TO_RAD);
			place.upInView(-blocks, shifts[i]);
		}
	}

	/** Whether a forearm reaches up to {@link #SEEN} within {@link #SIDE}. */
	private boolean isSeen() {
		Vector3f[] box = newBox();
		for (int i = 0; i < turns.length; i++) {
			if (arms.get(i).forearm == null) continue;
			see(arms.get(i).forearm, i, box);
			for (Vector3f corner : box) {
				if (corner.z > NEAR_PLANE && Math.abs(corner.x) <= SIDE * corner.z && corner.y >= SEEN * corner.z) {
					return true;
				}
			}
			// and where its edges leave that part of the view
			for (int from = 0; from < box.length; from++) {
				for (int axis = 1; axis < box.length; axis <<= 1) {
					int to = from ^ axis;
					if (to < from) continue;
					for (int side = -1; side <= 1; side += 2) {
						float a = box[from].x - side * SIDE * box[from].z;
						float b = box[to].x - side * SIDE * box[to].z;
						if (a > 0 == b > 0) continue;
						float share = a / (a - b);
						float ahead = Mth.lerp(share, box[from].z, box[to].z);
						if (ahead > NEAR_PLANE && Mth.lerp(share, box[from].y, box[to].y) >= SEEN * ahead) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	private boolean onCrosshair() {
		Vector3f[] box = newBox();
		for (int i = 0; i < turns.length; i++) {
			for (Vector3f[] at : arms.get(i).boxes) {
				see(at, i, box);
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

	private static Vector3f[] newBox() {
		Vector3f[] box = new Vector3f[8];
		for (int i = 0; i < box.length; i++) box[i] = new Vector3f();
		return box;
	}

	/** The corners as its user sees them once the arm is turned and moved. */
	private void see(Vector3f[] corners, int arm, Vector3f[] dest) {
		Vector3f joint = arms.get(arm).joint;
		for (int i = 0; i < dest.length; i++) {
			place.inView(step.set(corners[i]).sub(joint).rotate(turns[arm]).add(joint).add(shifts[arm]), dest[i]);
		}
	}
}
