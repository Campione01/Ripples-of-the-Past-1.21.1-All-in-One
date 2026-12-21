package rotp.core.subsystems.soul;

import java.util.ArrayList;
import java.util.List;

import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionMotion.Course;
import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;
import rotp.core.subsystems.soul.SoulAscensionMotion.Line;
import rotp.core.subsystems.soul.SoulAscensionMotion.Obstacles;
import rotp.core.subsystems.soul.SoulAscensionMotion.Pose;
import rotp.core.subsystems.soul.SoulAscensionMotion.View;

import net.minecraft.world.phys.Vec3;

/**
 * The slanted ascension's arithmetic (SoulAscensionMotion): the path, 8 up and 6.4 away over any life, at rest sideways at
 * both ends; the way it takes, behind the body unless that is barred, then the most open of eight, and straight up where
 * all are or under a low ceiling; the crown and its light slanted over the path; the fades near the eye and the light's
 * axis; the pose at each key frame and how a player's look leads it.
 */
public final class SoulAscensionMotionSmokeTest {
	private static final int LIFE = 200;
	// the design's table: every tenth of the life, blocks away from the body and up, rounded to two decimals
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
		// heading west (yaw 90 is -x)
		for (int life : new int[] {LIFE, 60, 450}) {
			for (int i = 0; i < PATH.length; i++) {
				Vec3 at = SoulAscensionMotion.offset(life * i / 10.0D, life, 90.0F, 1.0F);
				check(Math.abs(-at.x - PATH[i][0]) <= 0.0051D && Math.abs(at.y - PATH[i][1]) <= 0.0051D
						&& Math.abs(at.z) < 1.0E-9D, "a soul of " + life + " ticks is at " + at + " " + i
								+ " tenths into its life; expected " + PATH[i][0] + " west and " + PATH[i][1] + " up");
			}
		}
		Vec3 end = SoulAscensionMotion.offset(LIFE, LIFE, 90.0F, 1.0F);
		check(Math.abs(end.y - 8.0D) < 1.0E-9D && Math.abs(end.x + 6.4D) < 1.0E-9D
				&& SoulAscensionMotion.offset(LIFE + 5.0D, LIFE, 90.0F, 1.0F).equals(end),
				"the soul ends its way at " + end + "; 8 up, 6.4 away, and stays there");
		double first = step(0);
		double last = step(LIFE - 1);
		double fastest = 0.0D;
		boolean back = false;
		for (int tick = 0; tick < LIFE; tick++) {
			fastest = Math.max(fastest, step(tick));
			back |= step(tick) < 0.0D || rise(tick) <= 0.0D;
		}
		check(first < 0.001D && last < 0.001D && fastest > 0.05D && fastest < 0.055D && !back,
				"sideways the soul moves " + first + " in its first tick, " + last + " in its last, " + fastest
						+ " at most; from rest to rest, under 0.055 a tick, always on");
		Vec3 straight = SoulAscensionMotion.offset(100.0D, LIFE, 90.0F, 0.0F);
		check(straight.horizontalDistance() == 0.0D && Math.abs(straight.y - 4.0D) < 1.0E-9D,
				"without slant the soul is at " + straight + " half way; 4 straight up");
		for (double up = 0.0D; up <= 8.0D; up += 0.25D) {
			double out = SoulAscensionMotion.outAt(up, 1.0F);
			double nearest = Double.POSITIVE_INFINITY;
			for (double age = 0.0D; age <= LIFE; age += 0.05D) {
				Vec3 at = SoulAscensionMotion.offset(age, LIFE, 90.0F, 1.0F);
				nearest = Math.min(nearest, Math.hypot(-at.x - out, at.y - up));
			}
			check(nearest < 0.003D, "the path passes " + up + " up at " + out + " away, " + nearest + " off the path");
		}
	}

	private static double step(int tick) {
		return SoulAscensionMotion.offset(tick, LIFE, 90.0F, 1.0F).x - SoulAscensionMotion.offset(tick + 1, LIFE, 90.0F, 1.0F).x;
	}

	private static double rise(int tick) {
		return SoulAscensionMotion.offset(tick + 1, LIFE, 90.0F, 1.0F).y - SoulAscensionMotion.offset(tick, LIFE, 90.0F, 1.0F).y;
	}

	private static void way() {
		// it died looking south (yaw 0): behind it is north, -z
		course("in an open field", OPEN, 0.0F, 180.0F, 1.0F);
		course("in an open field, turned", OPEN, 30.0F, -150.0F, 1.0F);
		// a cliff close behind bars the way behind and beside it; the first level way is taken, a quarter turn round
		course("with a cliff right behind", (x, y, z) -> y < 64 || z <= -2, 0.0F, -90.0F, 1.0F);
		// the cliff bars one side too: the free diagonal behind
		course("with a cliff behind and to the west", (x, y, z) -> y < 64 || z <= -2 && x <= 1 || x <= -2, 0.0F, -135.0F,
				1.0F);
		// deep in a dead end that is open ahead only
		course("in a dead end open to the south", (x, y, z) -> y < 64 || z <= 1 && (z < 0 || Math.abs(x) > 0) && y < 90, 0.0F,
				0.0F, 1.0F);
		// one point and the sky barred leave 0.75: still behind, although every other way is clear
		Obstacles beam = (x, y, z) -> y < 64 || z == -8 && y == 77 || z == -10 && y == 74;
		course("with a beam over the clouds behind", beam, 0.0F, 180.0F, 1.0F);
		course("with two of the way's points barred behind",
				(x, y, z) -> beam.at(x, y, z) || z == -8 && y == 73, 0.0F, -135.0F, 1.0F);
		// rock all round a cell of 5 by 5 by 4
		Obstacles cell = (x, y, z) -> !(Math.abs(x) <= 2 && Math.abs(z) <= 2 && y >= 64 && y < 68);
		course("in a cell in the rock", cell, 0.0F, 180.0F, 0.0F);
		// the bottom of a shaft: the sky over it, no way aside but a corner
		Obstacles shaft = (x, y, z) -> y < 64 || Math.abs(x) > 1 || Math.abs(z) > 1;
		course("at the bottom of a shaft", shaft, 0.0F, -135.0F, 0.0F);
		check(SoulAscensionMotion.crownHeight(shaft, ANCHOR, 180.0F, 0.0F) == 10.5D,
				"in a shaft open to the sky the crown hangs " + SoulAscensionMotion.crownHeight(shaft, ANCHOR, 180.0F, 0.0F)
						+ " up; at the open sky's 10.5");
		// a wood: half the ways' points barred in every direction leaves less slant, not none
		Obstacles wood = (x, y, z) -> y < 64 || (x != 0 || z != 0) && y >= 73 && y <= 76;
		Course under = SoulAscensionMotion.course(wood, ANCHOR, 0.0F);
		check(under.slant() > 0.0F && under.slant() < 1.0F && SoulAscensionMotion.mode(under.slant()) == Mode.UNDER_CEILING,
				"with the clouds' place barred everywhere the course is " + under + "; a smaller slant");
	}

	private static void course(String where, Obstacles obstacles, float yaw, float expectedYaw, float expectedSlant) {
		Course course = SoulAscensionMotion.course(obstacles, ANCHOR, yaw);
		Vec3 way = SoulAscensionMotion.heading(course.ascendYaw());
		Vec3 expected = SoulAscensionMotion.heading(expectedYaw);
		check(way.distanceTo(expected) < 1.0E-6D && course.slant() == expectedSlant, where + " a soul that died looking "
				+ yaw + " ascends toward " + course.ascendYaw() + " with a slant of " + course.slant() + "; expected "
				+ expectedYaw + " and " + expectedSlant);
	}

	private static void ceilings() {
		// a flat roof: its height over the ground, the slant it leaves, where the crown hangs
		double[][] roofs = {{2.0D, 0.0D, 2.2D}, {3.0D, 0.0D, 2.65D}, {4.0D, 0.0D, 3.65D}, {5.0D, 0.25D, 4.4D},
				{8.0D, 3.0D / 6.5D, 7.4D}, {11.0D, 0.85D, 10.4D}, {12.0D, 1.0D, 10.5D}, {40.0D, 1.0D, 10.5D}};
		for (double[] roof : roofs) {
			int y = 64 + (int) roof[0];
			Obstacles room = (x, by, z) -> by < 64 || by == y;
			Course course = SoulAscensionMotion.course(room, ANCHOR, 0.0F);
			double crown = SoulAscensionMotion.crownHeight(room, ANCHOR, course.ascendYaw(), course.slant());
			Mode mode = SoulAscensionMotion.mode(course.slant());
			Mode expected = roof[0] < 5.0D ? Mode.LOW_CEILING : roof[0] < 11.5D ? Mode.UNDER_CEILING : Mode.OPEN_SKY;
			check(Math.abs(course.slant() - roof[1]) < 1.0E-6D && Math.abs(crown - roof[2]) < 1.0E-9D && mode == expected,
					"under a roof " + roof[0] + " up the slant is " + course.slant() + ", the crown " + crown + " up, " + mode
							+ "; expected " + roof[1] + ", " + roof[2] + ", " + expected);
		}
		// open over the body, a roof from two blocks behind it on: the way under the roof counts
		Obstacles porch = (x, y, z) -> y < 64 || y == 70 && z <= -2;
		Course under = SoulAscensionMotion.course(porch, ANCHOR, 0.0F);
		check(SoulAscensionMotion.mode(under.slant()) == Mode.UNDER_CEILING
				&& Math.abs(SoulAscensionMotion.crownHeight(porch, ANCHOR, under.ascendYaw(), under.slant()) - 5.4D) < 1.0E-9D,
				"with a roof 6 up over the way alone the course is " + under + ", its crown "
						+ SoulAscensionMotion.crownHeight(porch, ANCHOR, under.ascendYaw(), under.slant())
						+ "; under that ceiling");
		// a hillside: the ground two blocks higher three blocks along the way is no ceiling
		course("on a hillside", (x, y, z) -> y < 64 || z <= -2 && y < 66, 0.0F, 180.0F, 1.0F);
	}

	private static void crown() {
		// heading south (yaw 0 is +z): away is z, up is y, the side is -x
		CrownFrame crown = SoulAscensionMotion.crown(0.0F, 1.0F, 10.5D);
		near("the crown's middle", crown.middle(), new Vec3(0.0D, 10.5D, 7.6D));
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
			Line line = SoulAscensionMotion.filament(i, 0.0F, 1.0F, 10.5D, 1.0D);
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
			Line straight = SoulAscensionMotion.filament(i, 0.0F, 0.0F, 2.65D, 1.0D);
			check(straight.foot().subtract(straight.top()).horizontalDistance() == 0.0D, "under a low ceiling filament " + i
					+ " falls aslant, from " + straight.top() + " to " + straight.foot());
		}
		double veil = Math.toDegrees(Math.atan2(crown.middle().z - SoulAscensionMotion.lightFoot(0.0F, 1.0F).z,
				crown.middle().y - SoulAscensionMotion.lightFoot(0.0F, 1.0F).y));
		check(veil > 33.0D && veil < 36.0D, "the light's way down leans " + veil + " degrees; about 34 at full slant");
		for (double share : new double[] {0.0D, 0.5D, 1.0D}) {
			Vec3 a = SoulAscensionMotion.strand(0, share, 30.0D, 0.0F, 1.0F);
			Vec3 b = SoulAscensionMotion.strand(1, share, 30.0D, 0.0F, 1.0F);
			Vec3 path = SoulAscensionMotion.offset(LIFE * (0.02D + 0.53D * share), LIFE, 0.0F, 1.0F);
			near("the strands' middle " + share + " up them", a.add(b).scale(0.5D), path);
			check(Math.abs(a.distanceTo(path) - (0.7D + 1.1D * share)) < 1.0E-9D, "a strand runs " + a.distanceTo(path)
					+ " off the path " + share + " up it; from 0.7 to 1.8");
		}
		Vec3 wall = SoulAscensionMotion.beside(4.3D, 3.4D, 0.0F, 1.0F);
		check(Math.abs(wall.x + 3.4D) < 1.0E-9D && Math.abs(wall.z - SoulAscensionMotion.outAt(4.3D, 1.0F)) < 1.0E-9D,
				"a wall beside the path stands at " + wall);
		// a crown right over a body keeps the filaments it had: from the opening's rim, leaning out a little
		Line upright = SoulAscensionMotion.uprightFilament(1, false, 0.0D, 10.5D, 1.0D);
		double bearing = Math.toRadians(200.0D);
		near("an upright filament's top", upright.top(), new Vec3(Math.cos(bearing) * 0.45D, 10.35D, Math.sin(bearing) * 0.45D));
		check(Math.abs(upright.foot().y - 0.5D) < 1.0E-9D && Math.abs(upright.foot().horizontalDistance()
				- (0.45D + Math.tan(Math.toRadians(5.0D)) * 9.85D)) < 1.0E-9D, "an upright filament's foot is " + upright.foot());
	}

	private static void fades() {
		Vec3 crown = SoulAscensionMotion.crown(0.0F, 1.0F, 10.5D).middle();
		double farthest = 0.0D;
		for (int tick = 0; tick <= LIFE; tick++) {
			Vec3 eyes = SoulAscensionMotion.offset(tick, LIFE, 0.0F, 1.0F).add(0.0D, 1.53D, 0.0D);
			farthest = Math.max(farthest, SoulAscensionMotion.axisDistance(eyes, Vec3.ZERO, crown));
		}
		check(farthest < 2.0D && SoulAscensionLook.nearAxisFactor((float) farthest) == 0.32F,
				"the soul's own eyes come " + farthest + " off the light's axis; within 2, where the light keeps to 0.32");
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
		check(SoulAscensionMotion.clock(30.0D, 60) == 100.0D && SoulAscensionMotion.clock(70.0D, 60) == 200.0D,
				"a soul of 60 ticks is at " + SoulAscensionMotion.clock(30.0D, 60) + " of its pose half way; at 100 of 200");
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
		// the body faces back to the place of death and follows only a look past a head's turn
		check(SoulAscensionMotion.restingBodyYaw(180.0F) == 0.0F && SoulAscensionMotion.restingBodyYaw(-150.0F) == 30.0F,
				"a soul that ascends north faces " + SoulAscensionMotion.restingBodyYaw(180.0F) + "; back south");
		check(SoulAscensionMotion.bodyYaw(0.0F, 54.0F, 180.0F, 50.0D, 51.0D) == 0.0F
				&& Math.abs(SoulAscensionMotion.bodyYaw(0.0F, 100.0F, 180.0F, 50.0D, 51.0D) - 10.0F) < 1.0E-3F
				&& Math.abs(SoulAscensionMotion.bodyYaw(0.0F, -100.0F, 180.0F, 50.0D, 51.0D) + 10.0F) < 1.0E-3F,
				"the body follows a look 54, 100 and -100 round to " + SoulAscensionMotion.bodyYaw(0.0F, 54.0F, 180.0F, 50.0D, 51.0D)
						+ ", " + SoulAscensionMotion.bodyYaw(0.0F, 100.0F, 180.0F, 50.0D, 51.0D) + ", "
						+ SoulAscensionMotion.bodyYaw(0.0F, -100.0F, 180.0F, 50.0D, 51.0D) + " in a tick; 0, 10, -10");
		float body = 120.0F;
		float largest = 0.0F;
		for (int tick = 140; tick < 155; tick++) {
			float next = SoulAscensionMotion.bodyYaw(body, 170.0F, 180.0F, tick, tick + 1);
			largest = Math.max(largest, Math.abs(next - body));
			body = next;
		}
		check(Math.abs(body) < 1.0E-3F && largest < 13.0F, "as its arms open the body turns back to " + body
				+ " by at most " + largest + " a tick; to 0 without a jerk");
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
