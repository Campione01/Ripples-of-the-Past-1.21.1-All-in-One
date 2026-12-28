package rotp.core.subsystems.soul;

import java.util.ArrayList;
import java.util.List;

import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionMotion.Course;
import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;
import rotp.core.subsystems.soul.SoulAscensionMotion.Line;
import rotp.core.subsystems.soul.SoulAscensionMotion.Obstacles;
import rotp.core.subsystems.soul.SoulAscensionMotion.Pose;
import rotp.core.subsystems.soul.SoulAscensionMotion.Span;
import rotp.core.subsystems.soul.SoulAscensionMotion.View;

import net.minecraft.world.phys.Vec3;

/**
 * The slanted ascension's arithmetic (SoulAscensionMotion): the path, at 1.16's speed whatever the life (0.04 blocks up
 * a tick, 0.032 away, 9 away at most), at rest sideways at both ends; the way it takes, ahead of the body, steeper over
 * a low wall, else the most open to its sides, and straight up where all are barred or under a low ceiling; the crown
 * and its light slanted over the path's end; the fades near the eye and the light's axis; the pose at each key frame,
 * run at a life's pace before its resolve phase and in that phase's own ticks, and how a player's look leads it.
 */
public final class SoulAscensionMotionSmokeTest {
	private static final int LIFE = 200;
	private static final Span SPAN = SoulAscensionMotion.span(LIFE);
	// a short life, the design's, and the longest (Resolve 5 in hardcore)
	private static final int[] LIVES = {60, LIFE, 450};
	// the design's table for a life of 200 ticks: every tenth of the life, blocks away from the body and up, rounded to
	// two decimals
	private static final double[][] PATH = {{0.00D, 0.00D}, {0.11D, 0.64D}, {0.50D, 1.39D}, {1.20D, 2.21D},
			{2.13D, 3.09D}, {3.20D, 4.00D}, {4.27D, 4.91D}, {5.20D, 5.79D}, {5.90D, 6.61D}, {6.29D, 7.36D},
			{6.40D, 8.00D}};
	// the design's key frames: tick; body lean, head pitch; right arm x, z, y; left arm x, z, y; right leg x, z; left leg
	// x, z
	private static final float[][] KEYS = {{0, 0, 0, 0, 4, 0, 0, -4, 0, 0, 2, 0, -2},
			{24, 12, 14, -10, 10, 0, -10, -10, 0, 10, 4, -2, -4}, {56, 20, 20, -20, 13, 0, -18, -13, 0, 16, 5, 4, -5},
			{96, 22, 22, -22, 14, -2, -20, -14, 2, 16, 5, 4, -5}, {122, 16, 16, -58, 18, -10, -16, -18, 4, 14, 6, 0, -6},
			{140, 6, 4, -28, 32, -8, -8, -30, 8, 12, 7, -4, -7}, {164, -14, -26, 10, 54, -12, 10, -54, 12, 12, 10, -6, -10},
			{200, -16, -30, 12, 60, -14, 12, -60, 14, 10, 11, -6, -11}};
	private static final Vec3 ANCHOR = new Vec3(0.5D, 64.0D, 0.5D);
	private static final Obstacles OPEN = (x, y, z) -> y < 64;
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulAscensionMotionSmokeTest() {}

	public static void run() {
		FAULTS.clear();
		path();
		way();
		ceilings();
		crown();
		fades();
		pose();
		look();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The soul's slanted ascension: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("The soul's slanted ascension: path, way, ceilings, crown, fades, pose and look checked");
	}

	private static void path() {
		// heading west (yaw 90 is -x): the design's table stretched to each life, up by the life and away by as far as
		// the life goes (9 at most)
		for (int life : LIVES) {
			Span span = SoulAscensionMotion.span(life);
			double up = 0.04D * life;
			double away = Math.min(0.032D * life, 9.0D);
			check(span.rise() == up && span.away() == away && span.crownUp() == up + 2.5D
					&& span.crownOut() == away + 1.2D, "a soul of " + life + " ticks ascends " + span + "; " + up
							+ " up, " + away + " away, its crown 2.5 over the end and 1.2 beyond it");
			for (int i = 0; i < PATH.length; i++) {
				Vec3 at = SoulAscensionMotion.offset(life * i / 10.0D, life, 90.0F, 1.0F);
				double west = PATH[i][0] * away / 6.4D;
				double high = PATH[i][1] * up / 8.0D;
				check(Math.abs(-at.x - west) <= 0.0051D * away / 6.4D && Math.abs(at.y - high) <= 0.0051D * up / 8.0D
						&& Math.abs(at.z) < 1.0E-9D, "a soul of " + life + " ticks is at " + at + " " + i
								+ " tenths into its life; expected " + west + " west and " + high + " up");
			}
			Vec3 end = SoulAscensionMotion.offset(life, life, 90.0F, 1.0F);
			check(Math.abs(end.y - up) < 1.0E-9D && Math.abs(end.x + away) < 1.0E-9D
					&& SoulAscensionMotion.offset(life + 5.0D, life, 90.0F, 1.0F).equals(end),
					"a soul of " + life + " ticks ends its way at " + end + "; " + up + " up, " + away
							+ " away, and stays there");
			double first = step(0, life);
			double last = step(life - 1, life);
			double fastest = 0.0D;
			boolean back = false;
			for (int tick = 0; tick < life; tick++) {
				fastest = Math.max(fastest, step(tick, life));
				back |= step(tick, life) < 0.0D || rise(tick, life) <= 0.0D;
			}
			check(first < 0.001D && last < 0.001D && fastest < 0.055D && (life > 281 || fastest > 0.05D) && !back,
					"sideways a soul of " + life + " ticks moves " + first + " in its first tick, " + last
							+ " in its last, " + fastest
							+ " at most; from rest to rest, under 0.055 a tick, always on");
			// as fast up as 1.16's soul, 0.04 a tick on the whole, and as fast as the design's as far into its life
			for (int tenth = 1; tenth < 10; tenth++) {
				double u = tenth / 10.0D;
				double speed = speed(u, life);
				double design = speed(u, LIFE);
				check(Math.abs(speed - design) < 1.0E-4D && Math.abs(speed - 0.04D * (0.72D + 1.68D * u * (1.0D - u)))
						< 1.0E-4D, "a soul of " + life + " ticks rises " + speed + " a tick " + tenth
								+ " tenths into its life, the soul of " + LIFE + " ticks " + design);
			}
			Vec3 straight = SoulAscensionMotion.offset(life / 2.0D, life, 90.0F, 0.0F);
			check(straight.horizontalDistance() == 0.0D && Math.abs(straight.y - up / 2.0D) < 1.0E-9D,
					"without slant a soul of " + life + " ticks is at " + straight + " half way; " + up / 2.0D
							+ " straight up");
			for (double share = 0.0D; share <= 1.0D; share += 1.0D / 32.0D) {
				double height = share * up;
				double out = SoulAscensionMotion.outAt(height, 1.0F, span);
				double nearest = Double.POSITIVE_INFINITY;
				for (double age = 0.0D; age <= life; age += life / 4000.0D) {
					Vec3 at = SoulAscensionMotion.offset(age, life, 90.0F, 1.0F);
					nearest = Math.min(nearest, Math.hypot(-at.x - out, at.y - height));
				}
				check(nearest < 0.003D * up / 8.0D, "the path of a soul of " + life + " ticks passes " + height
						+ " up at " + out + " away, " + nearest + " off the path");
			}
		}
	}

	private static double step(int tick, int life) {
		return SoulAscensionMotion.offset(tick, life, 90.0F, 1.0F).x
				- SoulAscensionMotion.offset(tick + 1, life, 90.0F, 1.0F).x;
	}

	private static double rise(int tick, int life) {
		return SoulAscensionMotion.offset(tick + 1, life, 90.0F, 1.0F).y
				- SoulAscensionMotion.offset(tick, life, 90.0F, 1.0F).y;
	}

	// how far up a tick a soul goes {@code u} into its life, over the tick round it
	private static double speed(double u, int life) {
		return SoulAscensionMotion.offset(u * life + 0.5D, life, 90.0F, 1.0F).y
				- SoulAscensionMotion.offset(u * life - 0.5D, life, 90.0F, 1.0F).y;
	}

	private static void way() {
		// the way its body faced, whichever that was
		for (int eighth = 0; eighth < 8; eighth++) {
			course("in an open field", OPEN, 45.0F * eighth, 45.0F * eighth, 1.0F);
		}
		// it died looking north (yaw 180), -z: a cliff close before it bars the way ahead and its diagonals; the first
		// of its sides is taken, along the cliff
		course("with a cliff right ahead", (x, y, z) -> y < 64 || z <= -2, 180.0F, -90.0F, 1.0F);
		// the cliff ends to the east and goes round to the west: the free diagonal ahead
		course("with a cliff ahead and to the west", (x, y, z) -> y < 64 || z <= -2 && x <= 0 || x <= -2, 180.0F,
				-135.0F, 1.0F);
		// deep in a dead end that is open behind only: never back, so straight up, its body as it was
		course("in a dead end open to the south", (x, y, z) -> y < 64 || z <= 1 && (z < 0 || Math.abs(x) > 0) && y < 90,
				180.0F, 180.0F, 0.0F);
		// a wall it meets above its top is no matter; one it would meet below makes its path steeper; a higher one
		// leads it along
		course("with a wall of 3 ahead", (x, y, z) -> y < 64 || z == -2 && y < 67, 180.0F, 180.0F, 1.0F);
		course("with a wall of 4 ahead", (x, y, z) -> y < 64 || z == -2 && y < 68, 180.0F, 180.0F, 0.6F);
		// the clouds over a path that only a wall makes steeper hang as under the open sky; under a roof they do not
		Obstacles wall = (x, y, z) -> y < 64 || z == -2 && y < 68;
		Obstacles porchWall = (x, y, z) -> wall.at(x, y, z) || y == 71;
		check(SoulAscensionMotion.mode(wall, ANCHOR, 180.0F, 0.6F, SPAN) == Mode.OPEN_SKY
				&& SoulAscensionMotion.mode(porchWall, ANCHOR, 180.0F, 0.3F, SPAN) == Mode.UNDER_CEILING
				&& SoulAscensionMotion.mode(wall, ANCHOR, 180.0F, 0.0F, SPAN) == Mode.LOW_CEILING,
				"over a wall the clouds are " + SoulAscensionMotion.mode(wall, ANCHOR, 180.0F, 0.6F, SPAN)
						+ ", under a roof too " + SoulAscensionMotion.mode(porchWall, ANCHOR, 180.0F, 0.3F, SPAN)
						+ ", straight up " + SoulAscensionMotion.mode(wall, ANCHOR, 180.0F, 0.0F, SPAN));
		course("with a wall of 5 ahead", (x, y, z) -> y < 64 || z == -2 && y < 69, 180.0F, -90.0F, 1.0F);
		// its face against a step of one block and against a wall of two
		Vec3 against = new Vec3(0.5D, 64.0D, 0.3D);
		course("against a step", (x, y, z) -> y < 64 || z == -1 && y < 65, against, 180.0F, 180.0F, 1.0F, SPAN);
		course("against a cliff", (x, y, z) -> y < 64 || z <= -1, against, 180.0F, -90.0F, 1.0F, SPAN);
		// a pit of one block by one, three deep and thirty deep
		course("in a pit of 3", (x, y, z) -> y < 67 && (x != 0 || z != 0 || y < 64), 180.0F, 180.0F, 0.3F);
		course("in a pit of 30", (x, y, z) -> y < 94 && (x != 0 || z != 0 || y < 64), 180.0F, 180.0F, 0.0F);
		// one point and the sky barred leave 0.75: still ahead, although every other way is clear
		Obstacles beam = (x, y, z) -> y < 64 || z == -8 && y == 77 || z == -10 && y == 74;
		course("with a beam over the clouds ahead", beam, 180.0F, 180.0F, 1.0F);
		course("with two of the way's points barred ahead",
				(x, y, z) -> beam.at(x, y, z) || z == -8 && y == 73, 180.0F, -135.0F, 1.0F);
		// rock all round a cell of 5 by 5 by 4
		Obstacles cell = (x, y, z) -> !(Math.abs(x) <= 2 && Math.abs(z) <= 2 && y >= 64 && y < 68);
		course("in a cell in the rock", cell, 180.0F, 180.0F, 0.0F);
		// the bottom of a shaft: the sky over it, no way aside
		Obstacles shaft = (x, y, z) -> y < 64 || Math.abs(x) > 1 || Math.abs(z) > 1;
		course("at the bottom of a shaft", shaft, 180.0F, 180.0F, 0.0F);
		check(SoulAscensionMotion.crownHeight(shaft, ANCHOR, 180.0F, 0.0F, SPAN) == 10.5D,
				"in a shaft open to the sky the crown hangs "
						+ SoulAscensionMotion.crownHeight(shaft, ANCHOR, 180.0F, 0.0F, SPAN)
						+ " up; at the open sky's 10.5");
		// a wood: half the ways' points barred in every direction leaves less slant, not none
		Obstacles wood = (x, y, z) -> y < 64 || (x != 0 || z != 0) && y >= 73 && y <= 76;
		Course under = SoulAscensionMotion.course(wood, ANCHOR, 180.0F, SPAN);
		check(under.slant() > 0.0F && under.slant() < 1.0F && SoulAscensionMotion.mode(under.slant()) == Mode.UNDER_CEILING,
				"with the clouds' place barred everywhere the course is " + under + "; a smaller slant");
		// every life's way is open in the open, ahead of the body; a cliff right ahead turns a short life's and a long
		// one's
		for (int life : LIVES) {
			Span span = SoulAscensionMotion.span(life);
			course("in an open field, a soul of " + life + " ticks", OPEN, ANCHOR, 180.0F, 180.0F, 1.0F, span);
			course("with a cliff right ahead, a soul of " + life + " ticks", (x, y, z) -> y < 64 || z <= -2, ANCHOR,
					180.0F, -90.0F, 1.0F, span);
		}
	}

	private static void course(String where, Obstacles obstacles, float yaw, float expectedYaw, float expectedSlant) {
		course(where, obstacles, ANCHOR, yaw, expectedYaw, expectedSlant, SPAN);
	}

	private static void course(String where, Obstacles obstacles, Vec3 anchor, float yaw, float expectedYaw,
			float expectedSlant, Span span) {
		Course course = SoulAscensionMotion.course(obstacles, anchor, yaw, span);
		Vec3 way = SoulAscensionMotion.heading(course.ascendYaw());
		Vec3 expected = SoulAscensionMotion.heading(expectedYaw);
		check(way.distanceTo(expected) < 1.0E-6D && course.slant() == expectedSlant, where + " a soul that died looking "
				+ yaw + " ascends toward " + course.ascendYaw() + " with a slant of " + course.slant() + "; expected "
				+ expectedYaw + " and " + expectedSlant);
	}

	private static void ceilings() {
		// a flat roof: its height over the ground, how long the soul lives, the slant it leaves, where the crown hangs;
		// under a low ceiling straight up whatever the life, open from a block over the life's crown on
		double[][] roofs = {{2.0D, LIFE, 0.0D, 2.2D}, {3.0D, LIFE, 0.0D, 2.65D}, {4.0D, LIFE, 0.0D, 3.65D},
				{5.0D, LIFE, 0.25D, 4.4D}, {8.0D, LIFE, 3.0D / 6.5D, 7.4D}, {11.0D, LIFE, 0.85D, 10.4D},
				{12.0D, LIFE, 1.0D, 10.5D}, {40.0D, LIFE, 1.0D, 10.5D}, {3.0D, 60, 0.0D, 2.65D},
				{4.0D, 60, 0.0D, 3.65D}, {5.0D, 60, 0.25D, 4.4D}, {6.0D, 60, 1.0D, 4.9D}, {3.0D, 450, 0.0D, 2.65D},
				{4.0D, 450, 0.0D, 3.65D}, {12.0D, 450, 7.0D / 16.5D, 11.4D}, {22.0D, 450, 1.0D, 20.5D}};
		for (double[] roof : roofs) {
			int y = 64 + (int) roof[0];
			int life = (int) roof[1];
			Span span = SoulAscensionMotion.span(life);
			Obstacles room = (x, by, z) -> by < 64 || by == y;
			Course course = SoulAscensionMotion.course(room, ANCHOR, 180.0F, span);
			double crown = SoulAscensionMotion.crownHeight(room, ANCHOR, course.ascendYaw(), course.slant(), span);
			Mode mode = SoulAscensionMotion.mode(course.slant());
			Mode expected = roof[2] == 0.0D ? Mode.LOW_CEILING : roof[2] < 1.0D ? Mode.UNDER_CEILING : Mode.OPEN_SKY;
			Vec3 end = SoulAscensionMotion.offset(life, life, course.ascendYaw(), course.slant());
			check(Math.abs(course.slant() - roof[2]) < 1.0E-6D && Math.abs(crown - roof[3]) < 1.0E-9D
					&& mode == expected && Math.abs(end.horizontalDistance() - span.away() * roof[2]) < 1.0E-6D,
					"under a roof " + roof[0] + " up a soul of " + life + " ticks slants by " + course.slant() + " to "
							+ end + ", the crown " + crown + " up, " + mode + "; expected " + roof[2] + ", " + roof[3]
							+ ", " + expected);
		}
		// open over the body, a roof from two blocks before it on: the way under the roof counts
		Obstacles porch = (x, y, z) -> y < 64 || y == 70 && z <= -2;
		Course under = SoulAscensionMotion.course(porch, ANCHOR, 180.0F, SPAN);
		double porchCrown = SoulAscensionMotion.crownHeight(porch, ANCHOR, under.ascendYaw(), under.slant(), SPAN);
		check(SoulAscensionMotion.mode(under.slant()) == Mode.UNDER_CEILING && Math.abs(porchCrown - 5.4D) < 1.0E-9D,
				"with a roof 6 up over the way alone the course is " + under + ", its crown " + porchCrown
						+ "; under that ceiling");
		// a hillside: the ground two blocks higher three blocks along the way is no ceiling
		course("on a hillside", (x, y, z) -> y < 64 || z <= -2 && y < 66, 180.0F, 180.0F, 1.0F);
	}

	private static void crown() {
		// heading south (yaw 0 is +z): away is z, up is y, the side is -x
		CrownFrame crown = SoulAscensionMotion.crown(0.0F, 1.0F, 10.5D, SPAN);
		near("the crown's middle", crown.middle(), new Vec3(0.0D, 10.5D, 7.6D));
		// whatever the life, 2.5 over the end of the path and 1.2 beyond it
		for (int life : LIVES) {
			Span span = SoulAscensionMotion.span(life);
			Vec3 over = SoulAscensionMotion.crown(0.0F, 1.0F, span.crownUp(), span).middle()
					.subtract(SoulAscensionMotion.offset(life, life, 0.0F, 1.0F));
			near("the crown of a soul of " + life + " ticks from the end of its path", over,
					new Vec3(0.0D, 2.5D, 1.2D));
		}
		near("the light behind the opening", crown.at(0.0D, 1.5D, 0.0D), new Vec3(0.0D, 11.967D, 7.912D));
		double tilt = Math.toDegrees(Math.acos(crown.up().y));
		check(Math.abs(tilt - 12.0D) < 1.0E-6D && crown.at(2.0D, 0.0D, 0.0D).y < 10.5D && crown.at(-2.0D, 0.0D, 0.0D).y > 10.5D
				&& Math.abs(crown.out().dot(crown.up())) < 1.0E-9D && crown.out().cross(crown.up()).distanceTo(crown.side()) < 1.0E-9D,
				"the crown tilts " + tilt + " with its outer rim at " + crown.at(2.0D, 0.0D, 0.0D)
						+ "; 12 degrees, the outer rim lower, its axes square");
		Vec3 end = SoulAscensionMotion.offset(LIFE, LIFE, 0.0F, 1.0F);
		check(Math.abs(end.horizontalDistance() - crown.middle().horizontalDistance()) <= 1.2D + 1.0E-9D && end.y < 10.5D,
				"the soul comes to rest at " + end + ", not under the opening at " + crown.middle());
		for (int i = 0; i < 5; i++) {
			Line line = SoulAscensionMotion.filament(i, 0.0F, 1.0F, 10.5D, 1.0D, SPAN);
			Vec3 down = line.foot().subtract(line.top());
			double lean = Math.toDegrees(Math.atan2(down.horizontalDistance(), -down.y));
			Vec3 local = crown.turned(line.top().subtract(crown.middle()));
			double out = Math.hypot(local.x, local.z);
			boolean reaches = i < 3;
			check(reaches ? lean >= 32.9D && lean <= 39.0D && Math.abs(line.foot().y - 0.4D) < 1.0E-9D
					&& line.foot().z >= 0.0D && line.foot().z <= 1.8D && Math.abs(line.foot().x) <= 1.6D
					: lean >= 30.0D && lean <= 42.0D && Math.abs(down.length() - 4.8D) < 1.0E-6D,
					"filament " + i + " leans " + lean + " degrees to " + line.foot() + ", " + down.length()
							+ " long; the long ones 33 to 39 to the ground round the body, the short 30 to 42 and 4.8 long");
			check(out >= 0.25D - 1.0E-9D && out <= 1.85D + 1.0E-9D && down.z < 0.0D,
					"filament " + i + " hangs " + out + " off the crown's axis at " + line.top() + "; from the opening's rim"
							+ " back toward the body");
			Line straight = SoulAscensionMotion.filament(i, 0.0F, 0.0F, 2.65D, 1.0D, SPAN);
			check(straight.foot().subtract(straight.top()).horizontalDistance() == 0.0D, "under a low ceiling filament " + i
					+ " falls aslant, from " + straight.top() + " to " + straight.foot());
		}
		double veil = Math.toDegrees(Math.atan2(crown.middle().z - SoulAscensionMotion.lightFoot(0.0F, 1.0F).z,
				crown.middle().y - SoulAscensionMotion.lightFoot(0.0F, 1.0F).y));
		check(veil > 33.0D && veil < 36.0D, "the light's way down leans " + veil + " degrees; about 34 at full slant");
		for (int life : LIVES) {
			Span span = SoulAscensionMotion.span(life);
			for (double share : new double[] {0.0D, 0.5D, 1.0D}) {
				Vec3 a = SoulAscensionMotion.strand(0, share, 30.0D, 0.0F, 1.0F, span);
				Vec3 b = SoulAscensionMotion.strand(1, share, 30.0D, 0.0F, 1.0F, span);
				Vec3 path = SoulAscensionMotion.offset(life * (0.02D + 0.53D * share), life, 0.0F, 1.0F);
				near("the strands' middle " + share + " up them, a soul of " + life + " ticks", a.add(b).scale(0.5D),
						path);
				check(Math.abs(a.distanceTo(path) - (0.7D + 1.1D * share)) < 1.0E-9D, "a strand runs "
						+ a.distanceTo(path) + " off the path " + share + " up it; from 0.7 to 1.8");
			}
		}
		Vec3 wall = SoulAscensionMotion.beside(4.3D, 3.4D, 0.0F, 1.0F, SPAN);
		check(Math.abs(wall.x + 3.4D) < 1.0E-9D
				&& Math.abs(wall.z - SoulAscensionMotion.outAt(4.3D, 1.0F, SPAN)) < 1.0E-9D,
				"a wall beside the path stands at " + wall);
		// a crown right over a body keeps the filaments it had: from the opening's rim, leaning out a little
		Line upright = SoulAscensionMotion.uprightFilament(1, false, 0.0D, 10.5D, 1.0D);
		double bearing = Math.toRadians(200.0D);
		near("an upright filament's top", upright.top(), new Vec3(Math.cos(bearing) * 0.45D, 10.35D, Math.sin(bearing) * 0.45D));
		check(Math.abs(upright.foot().y - 0.5D) < 1.0E-9D && Math.abs(upright.foot().horizontalDistance()
				- (0.45D + Math.tan(Math.toRadians(5.0D)) * 9.85D)) < 1.0E-9D, "an upright filament's foot is " + upright.foot());
	}

	private static void fades() {
		for (int life : LIVES) {
			Span span = SoulAscensionMotion.span(life);
			Vec3 top = SoulAscensionMotion.crown(0.0F, 1.0F, span.crownUp(), span).middle();
			double farthest = 0.0D;
			for (int tick = 0; tick <= life; tick++) {
				Vec3 eyes = SoulAscensionMotion.offset(tick, life, 0.0F, 1.0F).add(0.0D, 1.53D, 0.0D);
				farthest = Math.max(farthest, SoulAscensionMotion.axisDistance(eyes, Vec3.ZERO, top));
			}
			check(farthest < 2.0D && SoulAscensionLook.nearAxisFactor((float) farthest) == 0.32F,
					"the own eyes of a soul of " + life + " ticks come " + farthest + " off the light's axis; within 2,"
							+ " where the light keeps to 0.32");
		}
		Vec3 crown = SoulAscensionMotion.crown(0.0F, 1.0F, 10.5D, SPAN).middle();
		check(Math.abs(SoulAscensionMotion.axisDistance(new Vec3(12.0D, 1.62D, 0.0D), Vec3.ZERO, crown) - 12.0D) < 0.1D
				&& Math.abs(SoulAscensionMotion.axisDistance(new Vec3(0.0D, 20.0D, 7.6D), Vec3.ZERO, crown) - 9.5D) < 1.0E-9D,
				"the distance to the axis is not to the line from the body to the crown");
		check(SoulAscensionMotion.nearEyeFade(0.0D) == 0.0D && SoulAscensionMotion.nearEyeFade(1.6D) == 0.0D
				&& Math.abs(SoulAscensionMotion.nearEyeFade(2.4D) - 0.5D) < 1.0E-9D
				&& SoulAscensionMotion.nearEyeFade(3.2D) == 1.0D && SoulAscensionMotion.nearEyeFade(50.0D) == 1.0D,
				"the clouds near the eye: " + SoulAscensionMotion.nearEyeFade(1.6D) + " at 1.6, "
						+ SoulAscensionMotion.nearEyeFade(2.4D) + " at 2.4, " + SoulAscensionMotion.nearEyeFade(3.2D)
						+ " at 3.2; nothing, half, all");
	}

	private static void pose() {
		for (float[] key : KEYS) {
			double age = key[0];
			Pose pose = SoulAscensionMotion.humanoidPose(key[0], age, 1.0F, null);
			double spread = 2.4D * Math.sin(age * 2.0D * Math.PI / 64.0D + 0.5D);
			double lift = 1.8D * Math.cos(age * 2.0D * Math.PI / 76.0D);
			double legs = 2.8D * Math.sin(age * 2.0D * Math.PI / 84.0D);
			double[] actual = {pose.lean(), pose.headPitch(), pose.rightArmX() - lift, pose.rightArmZ() - spread,
					pose.rightArmY(), pose.leftArmX() - lift, pose.leftArmZ() + spread, pose.leftArmY(),
					pose.rightLegX() - legs, pose.rightLegZ(), pose.leftLegX() + legs, pose.leftLegZ()};
			for (int i = 0; i < actual.length; i++) {
				check(Math.abs(actual[i] - key[i + 1]) < 1.0E-3D, "at tick " + key[0] + " joint " + i + " of the pose is "
						+ actual[i] + " without its sway; the key frame has " + key[i + 1]);
			}
			check(pose.headYaw() == 0.0F && Math.abs(pose.roll()) <= 2.2F && Math.abs(pose.bob()) <= 0.055F,
					"at tick " + key[0] + " the head turns " + pose.headYaw() + ", the body rolls " + pose.roll() + " and bobs "
							+ pose.bob());
		}
		check(SoulAscensionMotion.humanoidPose(0.0D, 0.0D, 1.0F, null).roll() == 0.0F
				&& Math.abs(SoulAscensionMotion.humanoidPose(22.5D, 22.5D, 1.0F, null).roll() - 2.2F) < 1.0E-3F,
				"the body's roll does not come in from nothing to 2.2 degrees");
		check(Math.abs(SoulAscensionMotion.humanoidPose(40.0D, 0.0D, 1.0F, null).lean() - 16.0F) < 1.0E-3F
				&& Math.abs(SoulAscensionMotion.humanoidPose(32.0D, 0.0D, 1.0F, null).lean() - (12.0F + 8.0F * 0.15625F))
						< 1.0E-3F, "between its key frames the pose does not ease");
		check(Math.abs(SoulAscensionMotion.humanoidPose(96.0D, 0.0D, 0.0F, null).lean() - 14.3F) < 1.0E-3F
				&& SoulAscensionMotion.humanoidPose(200.0D, 0.0D, 0.0F, null).lean() == -16.0F
				&& SoulAscensionMotion.humanoidPose(96.0D, 0.0D, 0.5F, null).lean() == 22.0F,
				"straight up the body leans forward "
						+ SoulAscensionMotion.humanoidPose(96.0D, 0.0D, 0.0F, null).lean() + " and back "
						+ SoulAscensionMotion.humanoidPose(200.0D, 0.0D, 0.0F, null).lean() + "; 14.3 and 16");
		// before the resolve phase a life runs the key frames at its own pace, the phase in its own 60 ticks; a life of
		// 60 or less begins in it
		double[][] clocks = {{0, 200, 0}, {96, 200, 96}, {140, 200, 140}, {164, 200, 164}, {200, 200, 200},
				{0, 450, 0}, {195, 450, 70}, {390, 450, 140}, {414, 450, 164}, {450, 450, 200}, {500, 450, 200},
				{0, 60, 140}, {24, 60, 164}, {60, 60, 200}, {-5, 60, 140}, {0, 30, 170}, {-5, 120, 0}, {30, 120, 70}};
		for (double[] at : clocks) {
			double clock = SoulAscensionMotion.clock(at[0], (int) at[1]);
			check(Math.abs(clock - at[2]) < 1.0E-9D, "a soul of " + (int) at[1] + " ticks is at " + clock
					+ " of its pose " + at[0] + " ticks into its life; at " + at[2]);
		}
		float[][] simple = {{0, 0}, {24, 8}, {140, 12}, {170, -10}, {200, -12}};
		for (float[] key : simple) {
			Pose pose = SoulAscensionMotion.simplePose(key[0], key[0], null);
			check(Math.abs(pose.lean() - key[1]) < 1.0E-3F && Math.abs(pose.roll()) <= 2.0F && Math.abs(pose.bob()) <= 0.05F,
					"at tick " + key[0] + " a model that is no humanoid leans " + pose.lean() + "; " + key[1]);
		}
	}

	private static void look() {
		// a player's soul: the head follows the look until the arms open, then eases into the pose over 15 ticks
		View view = new View(-40.0F, 60.0F);
		Pose watching = SoulAscensionMotion.humanoidPose(96.0D, 0.0D, 1.0F, view);
		Pose easing = SoulAscensionMotion.humanoidPose(147.5D, 0.0D, 1.0F, view);
		Pose posed = SoulAscensionMotion.humanoidPose(155.0D, 0.0D, 1.0F, view);
		Pose alone = SoulAscensionMotion.humanoidPose(155.0D, 0.0D, 1.0F, null);
		check(watching.headYaw() == -40.0F && Math.abs(watching.headPitch() - (0.65F * 60.0F + 0.35F * 22.0F)) < 1.0E-3F,
				"a player's soul looking 40 aside and 60 down holds its head at " + watching.headYaw() + ", "
						+ watching.headPitch() + "; -40 and 46.7");
		check(Math.abs(easing.headYaw() + 20.0F) < 1.0E-3F && posed.headYaw() == 0.0F
				&& posed.headPitch() == alone.headPitch(), "as its arms open the head goes " + easing.headYaw() + " and "
						+ posed.headYaw() + " aside, " + posed.headPitch() + " down; half the way, then the pose's "
						+ alone.headPitch());
		check(SoulAscensionMotion.headYaw(170.0F, -120.0F) == -55.0F && SoulAscensionMotion.headYaw(-175.0F, 175.0F) == 10.0F,
				"a head turns " + SoulAscensionMotion.headYaw(170.0F, -120.0F) + " and "
						+ SoulAscensionMotion.headYaw(-175.0F, 175.0F) + " from the body; -55 at most, 10");
		// the body faces the way it ascends and follows only a look past a head's turn
		check(SoulAscensionMotion.bodyYaw(0.0F, 54.0F, 180.0F, 50.0D, 51.0D) == 0.0F
				&& Math.abs(SoulAscensionMotion.bodyYaw(0.0F, 100.0F, 180.0F, 50.0D, 51.0D) - 10.0F) < 1.0E-3F
				&& Math.abs(SoulAscensionMotion.bodyYaw(0.0F, -100.0F, 180.0F, 50.0D, 51.0D) + 10.0F) < 1.0E-3F,
				"the body follows a look 54, 100 and -100 round to " + SoulAscensionMotion.bodyYaw(0.0F, 54.0F, 180.0F, 50.0D, 51.0D)
						+ ", " + SoulAscensionMotion.bodyYaw(0.0F, 100.0F, 180.0F, 50.0D, 51.0D) + ", "
						+ SoulAscensionMotion.bodyYaw(0.0F, -100.0F, 180.0F, 50.0D, 51.0D) + " in a tick; 0, 10, -10");
		float body = 120.0F;
		float largest = 0.0F;
		for (int tick = 140; tick < 155; tick++) {
			float next = SoulAscensionMotion.bodyYaw(body, 170.0F, 0.0F, tick, tick + 1);
			largest = Math.max(largest, Math.abs(next - body));
			body = next;
		}
		check(Math.abs(body) < 1.0E-3F && largest < 13.0F, "as its arms open the body turns to " + body
				+ " by at most " + largest + " a tick; to its way, 0, without a jerk");
	}

	private static void near(String what, Vec3 actual, Vec3 expected) {
		check(actual.distanceTo(expected) < 1.0E-3D, what + " is at " + actual + ", expected " + expected);
	}

	private static void check(boolean condition, String fault) {
		if (!condition) {
			FAULTS.add(fault);
		}
	}
}
