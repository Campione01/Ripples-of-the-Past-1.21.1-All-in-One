package rotp.core.subsystems.soul;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/**
 * How a soul ascends, after Bucciarati's ascension in Vento Aureo (owner, 12-21): it leaves the body nearly straight up,
 * glides on and up the way the body faced (owner, 12-22) along a slanted S-curve while it looks down at those it
 * leaves, holds out a hand to them, and opens its arms as it comes to rest under the clouds, which hang ahead of it and
 * not over the body. This class holds every number of that motion: the path, the way it takes from the place of death
 * and how far it slants, the one geometry of the clouds and the light that both looks draw (SoulAscensionFx,
 * SoulRealLook), and the body's pose. Pure arithmetic, the same on the server and on its clients. Positions are blocks
 * from the place of death, the anchor; angles degrees. A soul ascends as fast as 1.16's rose (coordinator, 12-21): how
 * far it goes follows its life ({@link Span}).
 */
public final class SoulAscensionMotion {
	/** How far a soul comes a tick: up, as 1.16's rose, and away from the body at full slant; at most this far away. */
	public static final double RISE_PER_TICK = 0.04D;
	public static final double SLANT_PER_TICK = 0.032D;
	public static final double SLANT_MOST = 9.0D;

	/** The crown's middle over the path's end and, at full slant, beyond it; how far it tilts back toward the body. */
	public static final double CROWN_ABOVE_END = 2.5D;
	public static final double CROWN_BEYOND_END = 1.2D;
	public static final double CROWN_TILT = 12.0D;

	// the way: points that must be clear, three on the path (shares of how far it goes away and up) and three of the
	// clouds' (blocks from the crown's middle along the heading, up); a clear point weighs 3 and the sky over the crown
	// 2, 20 in all, so that a score is whole and equal scores tie
	private static final double[][] PATH_POINTS = {{0.3125D, 0.35D}, {0.65625D, 0.625D}, {0.96875D, 0.95D}};
	private static final double[][] CROWN_POINTS = {{0.0D, 0.0D}, {2.0D, 0.0D}, {0.0D, -1.5D}};
	private static final int POINT_SCORE = 3;
	private static final int SKY_SCORE = 2;
	private static final int SKY_BLOCKS = 4;
	private static final double FULL_SCORE = 20.0D;
	private static final int OPEN_SCORE = 15;
	private static final int ENCLOSED_SCORE = 8;
	/** The ways tried where the one ahead is barred, the nearest to it first; none leads back over the body. */
	private static final float[] WAY_TURNS = {45.0F, -45.0F, 90.0F, -90.0F};

	// a wall in the way: the two sides of the soul's body that must pass it (over its feet, ahead of its middle, to
	// either side), how finely the path is walked and its slant lessened, and down to which slant the way ahead is kept
	private static final double BODY_UP = 0.9D;
	private static final double BODY_AHEAD = 0.15D;
	private static final double BODY_SIDE = 0.25D;
	private static final int PATH_STEPS = 64;
	private static final int SLANT_STEPS = 10;
	private static final float KEPT_AHEAD = 0.5F;

	// the ceiling, searched up to CEILING_SEARCH over the crown: over the body, and along the way where the path is
	// near half way out (shares of how far it goes away and up), from the path's own height there (the ground may lie
	// higher there; that is no ceiling); open from OPEN_CEILING over the crown
	private static final double CEILING_SEARCH = 1.5D;
	private static final double MIDWAY_OUT = 3.0D / 6.4D;
	private static final double MIDWAY_UP = 3.8D / 8.0D;
	private static final double OPEN_CEILING = 1.0D;
	private static final double LOW_CEILING = SoulAscensionLook.LOW_CEILING;
	private static final double UNDER_CEILING_GAP = 0.6D;
	private static final double LOW_CEILING_GAP = 0.35D;
	private static final double LOWEST_CROWN = 2.2D;

	// the filaments: bearing round the crown (0 away from the body), out from its axis, below its middle
	private static final double[][] FILAMENT_TOPS = {{20.0D, 0.25D, 0.15D}, {200.0D, 0.45D, 0.15D},
			{115.0D, 0.55D, 0.15D}, {300.0D, 1.75D, 0.9D}, {165.0D, 1.85D, 0.9D}};
	/** The first three reach the ground. */
	public static final int LONG_FILAMENTS = 3;
	// a long one's foot: along the way from the body, to its side
	private static final double[][] FILAMENT_FEET = {{0.1D, 0.9D}, {0.7D, -1.6D}, {0.9D, 1.6D}};
	private static final double FOOT_UP = 0.4D;
	// a short one: lean toward the body, splay to the side; how long, against the crown's height
	private static final double[][] SHORT_FILAMENTS = {{32.0D, -14.0D}, {40.0D, 10.0D}};
	private static final double SHORT_SHARE = 4.8D / 10.5D;
	// the filaments round an upright crown (a soul's descent): bearing, out at the top, lean
	private static final double[][] UPRIGHT_FILAMENTS = {{20.0D, 0.25D, 3.0D}, {200.0D, 0.45D, 5.0D},
			{115.0D, 0.55D, 2.0D}, {300.0D, 1.75D, 6.0D}, {165.0D, 1.9D, 7.0D}};
	private static final double UPRIGHT_SHORT_SHARE = 0.4D;
	private static final double UPRIGHT_FOOT_UP = 0.5D;

	// the light's way down: its foot beside the body
	private static final double LIGHT_FOOT_OUT = 0.6D;
	private static final double LIGHT_FOOT_UP = 0.5D;
	/** The light's veil round that way, at the crown and at its foot. */
	public static final double VEIL_RADIUS_TOP = 1.4D;
	public static final double VEIL_RADIUS_FOOT = 2.4D;
	/** How far the light behind the crown's opening hangs along the crown's axis: the pixel look's, the realistic look's. */
	public static final double PIXEL_LIGHT_ABOVE = 0.6D;
	public static final double REAL_LIGHT_ABOVE = 1.5D;

	/**
	 * The two walls of cloud beside the path, the way ahead and behind left clear: how high as a share of the crown's
	 * height, how far to the side; the lower sheets farther out, so that they open downward like an arch.
	 */
	private static final double[][] WALLS = {{0.41D, 3.4D}, {0.44D, -3.4D}, {0.60D, 2.8D}, {0.57D, -2.8D}};
	private static final double WALL_THINNED = 0.8D;
	private static final double WALL_THINS_OVER = 2.0D;

	// the two strands that rise from the body along the path
	private static final double STRAND_FROM = 0.02D;
	private static final double STRAND_TO = 0.55D;
	private static final double STRAND_RADIUS = 0.7D;
	private static final double STRAND_RADIUS_TOP = 1.8D;
	private static final double STRAND_TURNS = 0.65D;
	private static final double STRAND_SPIN = -0.05D;
	// what shows of them: short at the body at first, then up to their end while their foot leaves the ground
	private static final double STRAND_LENGTH_BORN = 0.3D;
	private static final double STRAND_FOOT_RISE = 0.35D;

	/** Nearer to the eye than the first nothing of the clouds or the light shows; from the second on all of it. */
	public static final double NEAR_EYE_CLEAR = 1.6D;
	public static final double NEAR_EYE_FULL = 3.2D;

	/**
	 * The pose's timeline is a life of 200 ticks, its last 60 the resolve phase. Other lives run what comes before at
	 * their own pace and the resolve phase in its own ticks.
	 */
	private static final double CLOCK_TICKS = 200.0D;
	private static final double RESOLVE_TICKS = SoulEntity.RESOLVE_UP_DURATION;
	// a player's soul looks where the player looks until its arms open, then eases into the pose
	private static final double SCRIPT_FROM = 140.0D;
	private static final double SCRIPT_TICKS = 15.0D;
	private static final float HEAD_TURN = 55.0F;
	private static final float BODY_FOLLOW = 0.10F;
	private static final double VIEW_PITCH_SHARE = 0.65D;

	/**
	 * The humanoid pose's key frames, degrees, eased from one to the next: tick; how far the body leans forward; the
	 * head's pitch; right arm x, z, y; left arm x, z, y; right leg x, z; left leg x, z. It lifts off, looks down
	 * (56-96), holds out its right hand (122), gathers (140), opens its arms to the light (164) and dissolves.
	 */
	private static final double[][] HUMANOID_KEYS = {
			{0.0D, 0.0D, 0.0D, 0.0D, 4.0D, 0.0D, 0.0D, -4.0D, 0.0D, 0.0D, 2.0D, 0.0D, -2.0D},
			{24.0D, 12.0D, 14.0D, -10.0D, 10.0D, 0.0D, -10.0D, -10.0D, 0.0D, 10.0D, 4.0D, -2.0D, -4.0D},
			{56.0D, 20.0D, 20.0D, -20.0D, 13.0D, 0.0D, -18.0D, -13.0D, 0.0D, 16.0D, 5.0D, 4.0D, -5.0D},
			{96.0D, 22.0D, 22.0D, -22.0D, 14.0D, -2.0D, -20.0D, -14.0D, 2.0D, 16.0D, 5.0D, 4.0D, -5.0D},
			{122.0D, 16.0D, 16.0D, -58.0D, 18.0D, -10.0D, -16.0D, -18.0D, 4.0D, 14.0D, 6.0D, 0.0D, -6.0D},
			{140.0D, 6.0D, 4.0D, -28.0D, 32.0D, -8.0D, -8.0D, -30.0D, 8.0D, 12.0D, 7.0D, -4.0D, -7.0D},
			{164.0D, -14.0D, -26.0D, 10.0D, 54.0D, -12.0D, 10.0D, -54.0D, 12.0D, 12.0D, 10.0D, -6.0D, -10.0D},
			{200.0D, -16.0D, -30.0D, 12.0D, 60.0D, -14.0D, 12.0D, -60.0D, 14.0D, 10.0D, 11.0D, -6.0D, -11.0D}};
	/** Any other model only leans: tick, degrees forward. */
	private static final double[][] SIMPLE_KEYS = {{0.0D, 0.0D}, {24.0D, 8.0D}, {140.0D, 12.0D}, {170.0D, -10.0D},
			{200.0D, -12.0D}};
	// where little slant is left the body leans less far forward
	private static final float SHORT_SLANT = 0.5F;
	private static final double SHORT_SLANT_LEAN = 0.65D;
	/** What the body turns about: a humanoid's chest over its feet, at its scale; any other's middle. */
	public static final float HUMANOID_PIVOT = 0.90F;

	private SoulAscensionMotion() {}

	private static double smooth(double t) {
		double c = Mth.clamp(t, 0.0D, 1.0D);
		return c * c * (3.0D - 2.0D * c);
	}

	// ---- the path

	private static double riseShare(double u) {
		return 0.72D * u + 0.28D * smooth(u);
	}

	private static double slantShare(double u) {
		return 0.45D * smooth(u) + 0.55D * u * u * u * (10.0D - 15.0D * u + 6.0D * u * u);
	}

	/** How far through its life a soul is, 0 to 1. */
	private static double progress(double age, int initialLifeSpan) {
		return initialLifeSpan > 0 ? Mth.clamp(age / initialLifeSpan, 0.0D, 1.0D) : 1.0D;
	}

	/** How far a soul ascends over its life: up, and away from its body at full slant. */
	public record Span(double rise, double away) {
		/** Where the crown's middle hangs at full slant under an open sky: two and a half over the path's end. */
		public double crownUp() {
			return rise + CROWN_ABOVE_END;
		}

		public double crownOut() {
			return away + CROWN_BEYOND_END;
		}
	}

	/** How far a soul of {@code initialLifeSpan} ticks ascends: 8 up and 6.4 away over the design's 200. */
	public static Span span(int initialLifeSpan) {
		double life = Math.max(initialLifeSpan, 0);
		return new Span(RISE_PER_TICK * life, Math.min(SLANT_PER_TICK * life, SLANT_MOST));
	}

	/** The level direction of an entity's yaw. */
	public static Vec3 heading(float yaw) {
		double angle = Math.toRadians(yaw);
		return new Vec3(-Math.sin(angle), 0.0D, Math.cos(angle));
	}

	/** Where the soul is, from its anchor, {@code age} ticks into a life of {@code initialLifeSpan}. */
	public static Vec3 offset(double age, int initialLifeSpan, float ascendYaw, float slant) {
		return at(progress(age, initialLifeSpan), ascendYaw, slant, span(initialLifeSpan));
	}

	private static Vec3 at(double u, float ascendYaw, float slant, Span span) {
		return heading(ascendYaw).scale(span.away() * slant * slantShare(u))
				.add(0.0D, span.rise() * riseShare(u), 0.0D);
	}

	/** How old a soul of {@code initialLifeSpan} ticks is where its path passes {@code up} over the anchor. */
	public static double ageAt(double up, int initialLifeSpan) {
		return initialLifeSpan * progressAt(up, span(initialLifeSpan));
	}

	/** How far away from the body the path is where it passes {@code up} over the anchor. */
	public static double outAt(double up, float slant, Span span) {
		return span.away() * slant * slantShare(progressAt(up, span));
	}

	private static double progressAt(double up, Span span) {
		if (span.rise() <= 0.0D) {
			return 0.0D;
		}
		double share = Mth.clamp(up / span.rise(), 0.0D, 1.0D);
		double u = share;
		// the rise is a cubic near the diagonal: Newton's method settles at once
		for (int i = 0; i < 4; i++) {
			u -= (riseShare(u) - share) / (0.72D + 1.68D * u * (1.0D - u));
		}
		return u;
	}

	// ---- the way

	/** The blocks that stop light, and so bar the soul's way and the light's. */
	@FunctionalInterface
	public interface Obstacles {
		boolean at(int x, int y, int z);

		static Obstacles in(BlockGetter level) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			return (x, y, z) -> SoulAscensionLook.stopsLight(level, pos.set(x, y, z));
		}
	}

	/** The way a soul takes and how far its path slants: 1 under an open sky, less under a ceiling, 0 straight up. */
	public record Course(float ascendYaw, float slant) {}

	/**
	 * Chosen once, as the soul leaves its body: ahead, the way the body faced. A wall there makes the path steeper, so
	 * that the soul passes over it; where the wall is too high for that, or the way is barred farther on, the most open
	 * of the ways to the sides, the nearest to ahead first. Straight up, the body as it was, where all are barred or
	 * under a low ceiling.
	 */
	public static Course course(Obstacles obstacles, Vec3 anchor, float bodyYaw, Span span) {
		float ahead = Mth.wrapDegrees(bodyYaw);
		float way = ahead;
		int score = openScore(obstacles, anchor, ahead, span);
		float clear = clearSlant(obstacles, anchor, ahead, span);
		if (score < OPEN_SCORE || clear < KEPT_AHEAD) {
			for (float turn : WAY_TURNS) {
				float yaw = Mth.wrapDegrees(ahead + turn);
				int sideScore = openScore(obstacles, anchor, yaw, span);
				float sideClear = clearSlant(obstacles, anchor, yaw, span);
				if (sideScore * sideClear > score * clear) {
					way = yaw;
					score = sideScore;
					clear = sideClear;
				}
			}
		}
		float slant = Math.min(slant(ceilingOverWay(obstacles, anchor, way, span), score, span), clear);
		return new Course(slant > 0.0F ? way : ahead, slant);
	}

	/** How far the path toward {@code yaw} may slant and still keep the soul out of the walls: 1 where none is near. */
	private static float clearSlant(Obstacles obstacles, Vec3 anchor, float yaw, Span span) {
		for (int tenths = SLANT_STEPS; tenths > 0; tenths--) {
			float slant = tenths / (float) SLANT_STEPS;
			if (passes(obstacles, anchor, yaw, slant, span, BODY_SIDE)
					&& passes(obstacles, anchor, yaw, slant, span, -BODY_SIDE)) {
				return slant;
			}
		}
		return 0.0F;
	}

	// whether one side of the soul's body meets no wall: a block it would enter from the side. One it enters from below
	// is a ceiling, which has its own rule, and the way ends there
	private static boolean passes(Obstacles obstacles, Vec3 anchor, float yaw, float slant, Span span, double side) {
		Vec3 heading = heading(yaw);
		Vec3 from = anchor.add(-heading.z * side, BODY_UP, heading.x * side);
		if (at(obstacles, from)) {
			return true;
		}
		Vec3 ahead = from.add(heading.scale(BODY_AHEAD));
		double lastUp = from.y;
		for (int step = 0; step <= PATH_STEPS; step++) {
			Vec3 on = ahead.add(at(step / (double) PATH_STEPS, yaw, slant, span));
			if (at(obstacles, on)) {
				return !at(obstacles, new Vec3(on.x, lastUp, on.z));
			}
			lastUp = on.y;
		}
		return true;
	}

	private static int openScore(Obstacles obstacles, Vec3 anchor, float yaw, Span span) {
		Vec3 heading = heading(yaw);
		int score = 0;
		for (double[] point : PATH_POINTS) {
			Vec3 on = anchor.add(heading.scale(point[0] * span.away())).add(0.0D, point[1] * span.rise(), 0.0D);
			score += at(obstacles, on) ? 0 : POINT_SCORE;
		}
		Vec3 crown = anchor.add(heading.scale(span.crownOut())).add(0.0D, span.crownUp(), 0.0D);
		for (double[] point : CROWN_POINTS) {
			score += at(obstacles, crown.add(heading.scale(point[0])).add(0.0D, point[1], 0.0D)) ? 0 : POINT_SCORE;
		}
		for (int up = 1; up <= SKY_BLOCKS; up++) {
			if (at(obstacles, crown.add(0.0D, up, 0.0D))) {
				return score;
			}
		}
		return score + SKY_SCORE;
	}

	private static boolean at(Obstacles obstacles, Vec3 point) {
		return obstacles.at(Mth.floor(point.x), Mth.floor(point.y), Mth.floor(point.z));
	}

	private static float slant(double ceiling, int score, Span span) {
		double clear = span.crownUp() + OPEN_CEILING;
		if (ceiling >= clear && score >= OPEN_SCORE) {
			return 1.0F;
		}
		if (ceiling < LOW_CEILING || score < ENCLOSED_SCORE) {
			return 0.0F;
		}
		// a short life's crown may hang lower than a low ceiling
		double height = clear > LOW_CEILING
				? Mth.clamp((Math.min(ceiling, clear) - LOW_CEILING) / (clear - LOW_CEILING), 0.25D, 0.85D) : 0.85D;
		double open = Mth.clamp(score / FULL_SCORE / (OPEN_SCORE / FULL_SCORE), 0.35D, 1.0D);
		return (float) (height * open);
	}

	/** How high the first obstacle over {@code fromY} in a column stands over {@code anchorY}; infinite without one. */
	static double ceiling(Obstacles obstacles, double x, double fromY, double z, double anchorY, double search) {
		int top = Mth.floor(anchorY + search);
		for (int y = Mth.floor(fromY) + 1; y <= top; y++) {
			if (obstacles.at(Mth.floor(x), y, Mth.floor(z))) {
				return y - anchorY;
			}
		}
		return Double.POSITIVE_INFINITY;
	}

	private static double ceilingOverBody(Obstacles obstacles, Vec3 anchor, Span span) {
		return ceiling(obstacles, anchor.x, anchor.y, anchor.z, anchor.y, span.crownUp() + CEILING_SEARCH);
	}

	private static double ceilingMidway(Obstacles obstacles, Vec3 anchor, float yaw, Span span) {
		Vec3 midway = anchor.add(heading(yaw).scale(MIDWAY_OUT * span.away()));
		return ceiling(obstacles, midway.x, anchor.y + MIDWAY_UP * span.rise(), midway.z, anchor.y,
				span.crownUp() + CEILING_SEARCH);
	}

	private static double ceilingOverWay(Obstacles obstacles, Vec3 anchor, float yaw, Span span) {
		return Math.min(ceilingOverBody(obstacles, anchor, span), ceilingMidway(obstacles, anchor, yaw, span));
	}

	/** The form of the clouds over a course: a wall that only makes the path steeper leaves them the open sky's. */
	public static SoulAscensionLook.Mode mode(Obstacles obstacles, Vec3 anchor, float ascendYaw, float slant,
			Span span) {
		boolean open = slant > 0.0F && slant < 1.0F && slant(ceilingOverWay(obstacles, anchor, ascendYaw, span),
				openScore(obstacles, anchor, ascendYaw, span), span) == 1.0F;
		return open ? SoulAscensionLook.Mode.OPEN_SKY : mode(slant);
	}

	/** The form of the clouds where nothing but a ceiling lessens the slant. */
	public static SoulAscensionLook.Mode mode(float slant) {
		return slant >= 1.0F ? SoulAscensionLook.Mode.OPEN_SKY
				: slant > 0.0F ? SoulAscensionLook.Mode.UNDER_CEILING : SoulAscensionLook.Mode.LOW_CEILING;
	}

	/** How high over the anchor the crown hangs: at its height in the open, else just under the ceiling there. */
	public static double crownHeight(Obstacles obstacles, Vec3 anchor, float ascendYaw, float slant, Span span) {
		double open = span.crownUp();
		return switch (mode(obstacles, anchor, ascendYaw, slant, span)) {
			case OPEN_SKY -> open;
			case UNDER_CEILING -> Mth.clamp(ceilingOverWay(obstacles, anchor, ascendYaw, span) - UNDER_CEILING_GAP,
					LOWEST_CROWN, open);
			case LOW_CEILING -> Mth.clamp(ceilingOverBody(obstacles, anchor, span) - LOW_CEILING_GAP, LOWEST_CROWN,
					open);
		};
	}

	// ---- the clouds and the light

	/**
	 * The crown's own frame: its middle, {@code out} away from the place of death (the outer rim hangs lower), {@code up}
	 * along its axis, {@code side} level across the way.
	 */
	public record CrownFrame(Vec3 middle, Vec3 out, Vec3 up, Vec3 side) {
		public Vec3 at(double alongOut, double alongUp, double alongSide) {
			return new Vec3(middle.x + out.x * alongOut + up.x * alongUp + side.x * alongSide,
					middle.y + out.y * alongOut + up.y * alongUp + side.y * alongSide,
					middle.z + out.z * alongOut + up.z * alongUp + side.z * alongSide);
		}

		public CrownFrame moved(Vec3 by) {
			return new CrownFrame(middle.add(by), out, up, side);
		}

		/** A direction in the frame's axes. */
		public Vec3 turned(Vec3 direction) {
			return new Vec3(direction.dot(out), direction.dot(up), direction.dot(side));
		}
	}

	/** An ascension's crown, from the anchor, {@code height} up (lower than the span's under a ceiling). */
	public static CrownFrame crown(float ascendYaw, float slant, double height, Span span) {
		Vec3 heading = heading(ascendYaw);
		double tilt = Math.toRadians(CROWN_TILT * slant);
		double cos = Math.cos(tilt);
		double sin = Math.sin(tilt);
		return new CrownFrame(heading.scale(span.crownOut() * slant * height / span.crownUp()).add(0.0D, height, 0.0D),
				new Vec3(heading.x * cos, -sin, heading.z * cos), new Vec3(heading.x * sin, cos, heading.z * sin),
				new Vec3(-heading.z, 0.0D, heading.x));
	}

	/** The crown right over a descending soul's body, its middle at {@code y}. */
	public static CrownFrame uprightCrown(double y) {
		return new CrownFrame(new Vec3(0.0D, y, 0.0D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D),
				new Vec3(0.0D, 0.0D, 1.0D));
	}

	/** A line of light from the crown's opening down to its foot. */
	public record Line(Vec3 top, Vec3 foot) {}

	/**
	 * Filament {@code index} of an ascension, from the anchor: the first three to the ground round the body, two short.
	 *
	 * @param spread the crown's size against its full one
	 */
	public static Line filament(int index, float ascendYaw, float slant, double crownHeight, double spread, Span span) {
		CrownFrame crown = crown(ascendYaw, slant, crownHeight, span);
		if (slant <= 0.0F) {
			// the one light under a low ceiling falls straight
			return new Line(crown.at(0.0D, -0.1D, 0.0D), new Vec3(0.0D, UPRIGHT_FOOT_UP, 0.0D));
		}
		double[] placed = FILAMENT_TOPS[index];
		double bearing = Math.toRadians(placed[0]);
		double out = placed[1] * spread;
		Vec3 top = crown.at(Math.cos(bearing) * out, -placed[2], Math.sin(bearing) * out);
		Vec3 heading = heading(ascendYaw);
		if (index < LONG_FILAMENTS) {
			double[] foot = FILAMENT_FEET[index];
			return new Line(top, heading.scale(foot[0] * slant).add(crown.side().scale(foot[1])).add(0.0D, FOOT_UP, 0.0D));
		}
		double[] shaft = SHORT_FILAMENTS[index - LONG_FILAMENTS];
		double lean = Math.toRadians(shaft[0] * slant);
		double splay = Math.toRadians(shaft[1]);
		double length = SHORT_SHARE * crownHeight;
		return new Line(top, top.add(heading.scale(-Math.sin(lean) * Math.cos(splay) * length))
				.add(crown.side().scale(Math.sin(lean) * Math.sin(splay) * length))
				.add(0.0D, -Math.cos(lean) * length, 0.0D));
	}

	/** Filament {@code index} of a crown right over the body, whose feet are at {@code groundY}; one under a low ceiling. */
	public static Line uprightFilament(int index, boolean lowCeiling, double groundY, double crownY, double spread) {
		double[] placed = UPRIGHT_FILAMENTS[index];
		boolean toGround = lowCeiling || index < LONG_FILAMENTS;
		double top = toGround ? crownY - (lowCeiling ? 0.1D : 0.15D) : crownY - 0.9D;
		double length = toGround ? top - (groundY + UPRIGHT_FOOT_UP) : UPRIGHT_SHORT_SHARE * (crownY - groundY);
		double bearing = Math.toRadians(placed[0]);
		double out = lowCeiling ? 0.0D : placed[1] * spread;
		double foot = out + Math.tan(Math.toRadians(placed[2])) * length;
		return new Line(new Vec3(Math.cos(bearing) * out, top, Math.sin(bearing) * out),
				new Vec3(Math.cos(bearing) * foot, top - length, Math.sin(bearing) * foot));
	}

	/** Where the light's way down ends, beside the body, from the anchor. */
	public static Vec3 lightFoot(float ascendYaw, float slant) {
		return heading(ascendYaw).scale(LIGHT_FOOT_OUT * slant).add(0.0D, LIGHT_FOOT_UP, 0.0D);
	}

	/**
	 * A point of one of the two strands of vapour that rise from the body round its path, from the anchor.
	 *
	 * @param share 0 at the body to 1 where they end, a little over half the way up
	 */
	public static Vec3 strand(int strand, double share, double age, float ascendYaw, float slant, Span span) {
		Vec3 heading = heading(ascendYaw);
		double radius = Mth.lerp(share, STRAND_RADIUS, STRAND_RADIUS_TOP);
		double angle = Math.PI * strand + 2.0D * Math.PI * STRAND_TURNS * share + STRAND_SPIN * age;
		double out = Math.cos(angle) * radius;
		double side = Math.sin(angle) * radius;
		return at(Mth.lerp(share, STRAND_FROM, STRAND_TO), ascendYaw, slant, span)
				.add(heading.x * out - heading.z * side, 0.0D, heading.z * out + heading.x * side);
	}

	/** The strands' share of their way at {@code along} of what shows of them, {@code rise} of their rise done. */
	public static double strandShare(double along, double rise) {
		return Mth.lerp(along, STRAND_FOOT_RISE * rise, Mth.lerp(rise, STRAND_LENGTH_BORN, 1.0D));
	}

	/** A point beside the path (positive to its {@link CrownFrame#side}) at a height, from the anchor. */
	public static Vec3 beside(double up, double side, float ascendYaw, float slant, Span span) {
		Vec3 heading = heading(ascendYaw);
		double out = outAt(up, slant, span);
		return new Vec3(heading.x * out - heading.z * side, up, heading.z * out + heading.x * side);
	}

	/** How high over the anchor sheet {@code index} of the walls hangs. */
	public static double wallUp(int index, double crownHeight) {
		return WALLS[index][0] * crownHeight;
	}

	/** How far beside the path sheet {@code index} of the walls hangs, by its sign on which side. */
	public static double wallSide(int index) {
		return WALLS[index][1];
	}

	/**
	 * How much of a wall shows to {@code eye}: the one between it and the path thins out, so that no wall hides the soul
	 * from those who look on.
	 *
	 * @param eye from the anchor
	 */
	public static double wallShown(Vec3 eye, double up, double side, float ascendYaw, float slant, Span span) {
		Vec3 heading = heading(ascendYaw);
		double out = outAt(up, slant, span);
		double x = eye.x - heading.x * out;
		double z = eye.z - heading.z * out;
		double beyond = (heading.x * z - heading.z * x) * Math.signum(side);
		double facing = beyond / Math.max(Math.hypot(x, z), 1.0E-6D);
		return 1.0D - WALL_THINNED * smooth((beyond - Math.abs(side)) / WALL_THINS_OVER) * smooth((facing - 0.45D) / 0.35D);
	}

	/** How far {@code eye} is from the light's axis, the line from the place of death to the crown's middle. */
	public static double axisDistance(Vec3 eye, Vec3 anchor, Vec3 crown) {
		Vec3 axis = crown.subtract(anchor);
		double along = axis.lengthSqr() > 0.0D ? Mth.clamp(eye.subtract(anchor).dot(axis) / axis.lengthSqr(), 0.0D, 1.0D)
				: 0.0D;
		return eye.distanceTo(anchor.add(axis.scale(along)));
	}

	/** How much of the clouds and the light shows {@code distance} from the eye: nothing in its face. */
	public static double nearEyeFade(double distance) {
		return smooth((distance - NEAR_EYE_CLEAR) / (NEAR_EYE_FULL - NEAR_EYE_CLEAR));
	}

	// ---- the pose

	/**
	 * The soul's body at one moment, degrees: how far it leans forward (negative: back, its chest to the light) and rolls,
	 * and how far it bobs (blocks), for the whole model; the head against the body and the limbs, for a humanoid one.
	 */
	public record Pose(float lean, float roll, float bob, float headYaw, float headPitch, float rightArmX, float rightArmZ,
			float rightArmY, float leftArmX, float leftArmZ, float leftArmY, float rightLegX, float rightLegZ,
			float leftLegX, float leftLegZ) {}

	/** Where a player's soul looks: from its body (within a head's turn), and up or down. */
	public record View(float headYaw, float pitch) {}

	/** The pose's time, 0 to 200, whatever the soul's life; a life of 60 ticks or less begins in its resolve phase. */
	public static double clock(double age, int initialLifeSpan) {
		double left = initialLifeSpan - age;
		if (left <= RESOLVE_TICKS || initialLifeSpan <= RESOLVE_TICKS) {
			return CLOCK_TICKS - Mth.clamp(left, 0.0D, RESOLVE_TICKS);
		}
		return (CLOCK_TICKS - RESOLVE_TICKS) * Math.max(age, 0.0D) / (initialLifeSpan - RESOLVE_TICKS);
	}

	// 0 while a player's soul looks where the player does, 1 once it holds its pose
	private static double scripted(double clock) {
		return smooth((clock - SCRIPT_FROM) / SCRIPT_TICKS);
	}

	private static double[] keyed(double[][] keys, double clock) {
		int next = 1;
		while (next < keys.length - 1 && clock > keys[next][0]) {
			next++;
		}
		double[] from = keys[next - 1];
		double[] to = keys[next];
		double t = smooth((clock - from[0]) / (to[0] - from[0]));
		double[] out = new double[from.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = Mth.lerp(t, from[i], to[i]);
		}
		return out;
	}

	private static double wave(double age, double ticks) {
		return Math.sin(age * 2.0D * Math.PI / ticks);
	}

	/**
	 * A humanoid soul's pose, with the slow sway of a body that weighs nothing.
	 *
	 * @param view where a player looks, null for any other soul
	 */
	public static Pose humanoidPose(double clock, double age, float slant, @Nullable View view) {
		double[] key = keyed(HUMANOID_KEYS, clock);
		double lean = key[1] > 0.0D && slant < SHORT_SLANT
				? key[1] * (SHORT_SLANT_LEAN + (1.0D - SHORT_SLANT_LEAN) * slant) : key[1];
		double headYaw = 0.0D;
		double headPitch = key[2];
		if (view != null) {
			double script = scripted(clock);
			headYaw = view.headYaw() * (1.0D - script);
			headPitch = Mth.lerp(script, Mth.lerp(VIEW_PITCH_SHARE, key[2], view.pitch()), key[2]);
		}
		double armSpread = 2.4D * Math.sin(age * 2.0D * Math.PI / 64.0D + 0.5D);
		double armLift = 1.8D * Math.cos(age * 2.0D * Math.PI / 76.0D);
		double legs = 2.8D * wave(age, 84.0D);
		return new Pose((float) lean, (float) (2.2D * wave(age, 90.0D) * smooth(age / 20.0D)),
				(float) (0.055D * wave(age, 72.0D)), (float) headYaw, (float) headPitch,
				(float) (key[3] + armLift), (float) (key[4] + armSpread), (float) key[5],
				(float) (key[6] + armLift), (float) (key[7] - armSpread), (float) key[8],
				(float) (key[9] + legs), (float) key[10], (float) (key[11] - legs), (float) key[12]);
	}

	/** The pose of a soul whose model is no humanoid: the whole of it leans and sways. */
	public static Pose simplePose(double clock, double age, @Nullable View view) {
		float headYaw = 0.0F;
		float headPitch = 0.0F;
		if (view != null) {
			float free = (float) (1.0D - scripted(clock));
			headYaw = view.headYaw() * free;
			headPitch = view.pitch() * free;
		}
		return new Pose((float) keyed(SIMPLE_KEYS, clock)[1], (float) (2.0D * wave(age, 90.0D)),
				(float) (0.05D * wave(age, 72.0D)), headYaw, headPitch, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
				0.0F);
	}

	/**
	 * Which way a player's soul faces a tick on: the way it ascends, as its body faced; it follows the look gently once
	 * that turns past what a head can, and eases back to its way as the arms open.
	 */
	public static float bodyYaw(float bodyYaw, float viewYaw, float ascendYaw, double clockBefore, double clock) {
		double script = scripted(clock);
		if (script > 0.0D) {
			double before = scripted(clockBefore);
			double share = before < 1.0D ? (script - before) / (1.0D - before) : 1.0D;
			return Mth.rotLerp((float) share, bodyYaw, ascendYaw);
		}
		return Math.abs(Mth.wrapDegrees(viewYaw - bodyYaw)) > HEAD_TURN ? Mth.rotLerp(BODY_FOLLOW, bodyYaw, viewYaw) : bodyYaw;
	}

	/** A player's look from the body, no farther round than a head turns. */
	public static float headYaw(float viewYaw, float bodyYaw) {
		return Mth.clamp(Mth.wrapDegrees(viewYaw - bodyYaw), -HEAD_TURN, HEAD_TURN);
	}
}
