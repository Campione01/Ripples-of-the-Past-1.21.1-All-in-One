package rotp.core.client.entityrender.stand;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import org.joml.Matrix4f;

/**
 * Silver Chariot's burning rapier on the client: when the blade catches fire and goes out as the cue and the flag tell it
 * (one event each, whichever comes first), how strongly it burns over time, where its flames stand and face, and what is
 * cleared when the player leaves the world.
 */
public final class RapierFireChecks {
	private static int checks;

	private RapierFireChecks() {}

	public static int runChecks(Path root) throws IOException {
		checks = 0;
		verifyFlagWithoutCue();
		verifyCueBeforeFlag();
		verifyFlagBeforeCue();
		verifyStrength();
		verifyForget();
		verifyCueIds(root);
		verifyBladePoints();
		verifyAxes();
		verifyCorners();
		verifySort();
		verifyCapacity();
		return checks;
	}

	/** A player outside the interplay gets no cue: the flag alone tells the fire's start and end. */
	private static void verifyFlagWithoutCue() {
		RapierFire.State state = new RapierFire.State();
		check(state.observe(false, false, 5) == RapierFire.Event.NONE, "an unlit blade that stays unlit is no event");
		check(state.observe(true, false, 10) == RapierFire.Event.IGNITE, "the flag turning on lights the blade");
		check(state.burst && state.lit, "lighting the blade leaves a burst of flame to show");
		check(state.observe(true, false, 11) == RapierFire.Event.NONE, "a blade that keeps burning is no new event");
		check(state.observe(false, true, 40) == RapierFire.Event.DOUSE, "the flag turning off in water or rain is a douse");
		check(state.steam && !state.smoke, "a douse leaves steam, not smoke");
		check(state.observe(false, true, 41) == RapierFire.Event.NONE, "an unlit blade in the rain is no second douse");

		RapierFire.State burnsOut = new RapierFire.State();
		burnsOut.observe(true, false, 10);
		check(burnsOut.observe(false, false, 310) == RapierFire.Event.BURN_OUT, "the flag turning off when dry is a burn-out");
		check(burnsOut.smoke && !burnsOut.steam, "a burn-out leaves smoke, not steam");
		check(burnsOut.observe(true, false, 330) == RapierFire.Event.IGNITE, "the blade can catch again later");
	}

	/** The players in the interplay get the cue before the flag reaches them: the flag's change is the same event. */
	private static void verifyCueBeforeFlag() {
		RapierFire.State state = new RapierFire.State();
		check(state.cue(true, 100) == RapierFire.Event.IGNITE, "the ignition cue lights the blade at once");
		check(state.observe(false, false, 101) == RapierFire.Event.NONE && state.lit,
				"the flag still off right after the ignition cue is old, not a burn-out");
		check(state.observe(true, false, 102) == RapierFire.Event.NONE, "the flag catching up with the cue is no second ignition");
		check(state.cue(true, 150) == RapierFire.Event.NONE, "a cue for a blade already burning is no second ignition");

		check(state.cue(false, 200) == RapierFire.Event.DOUSE, "the extinguish cue puts the blade out at once");
		check(!state.lit && state.steam, "the extinguish cue leaves steam");
		check(state.observe(true, false, 201) == RapierFire.Event.NONE && !state.lit,
				"the flag still on right after the extinguish cue is old, not a new fire");
		check(state.observe(false, false, 202) == RapierFire.Event.NONE, "the flag catching up with the douse is no burn-out");
		check(!state.smoke, "a douse the cue told is no burn-out smoke");
		check(state.observe(true, false, 200 + RapierFire.SAME_EVENT_TICKS + 5) == RapierFire.Event.IGNITE,
				"a flag on well after the douse is a new fire");
	}

	/** The flag reached this player first and was taken for a burn-out: the cue right after says it was water. */
	private static void verifyFlagBeforeCue() {
		RapierFire.State state = new RapierFire.State();
		state.observe(true, false, 10);
		check(state.observe(false, false, 50) == RapierFire.Event.BURN_OUT, "a dry flag change alone reads as a burn-out");
		check(state.cue(false, 51) == RapierFire.Event.DOUSE, "the extinguish cue right after turns the burn-out into a douse");
		check(state.steam && !state.smoke, "the douse replaces the burn-out smoke with steam");
		check(state.cue(false, 52) == RapierFire.Event.NONE, "a second extinguish cue is no second hiss");

		RapierFire.State late = new RapierFire.State();
		late.observe(true, false, 10);
		late.observe(false, false, 50);
		check(late.cue(false, 50 + RapierFire.SAME_EVENT_TICKS + 1) == RapierFire.Event.NONE,
				"an extinguish cue long after the blade went out is another event, not this one");
	}

	private static void verifyStrength() {
		RapierFire.State state = new RapierFire.State();
		check(state.strength(0.0F) == 0.0F, "a blade never lit shows no flame");
		state.observe(true, false, 10);
		check(state.strength(10.0F) == 0.0F, "the flame starts from nothing as the blade catches");
		check(near(state.strength(10.0F + RapierFire.RAMP_TICKS * 0.5F), 0.5F), "the flame grows over its first ticks");
		check(state.strength(10.0F + RapierFire.RAMP_TICKS) == 1.0F, "then burns fully");
		check(state.strength(200.0F) == 1.0F, "and keeps burning fully");
		check(near(state.flare(10.0F), 1.0F + RapierFire.FLARE), "the flames leap as the blade catches");
		check(state.flare(10.0F + RapierFire.FLARE_TICKS * 0.5F) > 1.0F, "the leap settles over a few ticks");
		check(state.flare(10.0F + RapierFire.FLARE_TICKS) == 1.0F, "then the flames keep their height");

		state.observe(false, false, 300);
		check(state.strength(300.0F) == 1.0F, "a burn-out starts from the full flame");
		check(near(state.strength(300.0F + RapierFire.DIE_DOWN_TICKS * 0.5F), 0.5F), "and dies down");
		check(state.strength(300.0F + RapierFire.DIE_DOWN_TICKS) == 0.0F, "until it is gone");
		check(state.flare(300.0F) == 1.0F, "an unlit blade does not leap");

		RapierFire.State doused = new RapierFire.State();
		doused.observe(true, false, 10);
		doused.observe(false, true, 300);
		check(doused.strength(300.0F) == 0.0F, "water puts the flame out at once");

		RapierFire.State seen = new RapierFire.State();
		seen.lit = true;
		check(seen.strength(5.0F) == 1.0F && seen.flare(5.0F) == 1.0F,
				"a blade that came into view burning burns fully, with no leap");

		check(!state.finished(305), "a dying flame is kept while it fades");
		state.smoke = false;
		state.burst = false;
		check(state.finished(300 + RapierFire.DIE_DOWN_TICKS + 3), "a flame gone out, its bursts shown, is forgotten");
		RapierFire.State waiting = new RapierFire.State();
		waiting.observe(true, false, 10);
		waiting.observe(false, false, 300);
		check(!waiting.finished(300 + RapierFire.DIE_DOWN_TICKS + 3), "its smoke not yet shown keeps it a while");
		check(waiting.finished(300 + RapierFire.FORGET_TICKS + 1), "but not for ever, when the Stand is never drawn");
		check(!seen.finished(1000), "a burning blade is never forgotten");
	}

	private static void verifyForget() {
		RapierFire.forget();
		RapierFire.trackForTest(1);
		RapierFire.trackForTest(2);
		check(RapierFire.trackedForTest() == 2, "the test hook tracks blades");
		RapierFire.forget();
		check(RapierFire.trackedForTest() == 0, "leaving the world or the server forgets every blade");
	}

	private static void verifyCueIds(Path root) throws IOException {
		String stand = Files.readString(root.resolve("src/main/java/rotp/core/powersystem/standpower/entity/StandEntity.java"));
		check(stand.contains("JojoMod.resLoc(\"" + RapierFire.FLAME_RAPIER.getPath() + "\")")
				&& RapierFire.FLAME_RAPIER.getNamespace().equals("jojo_ripples"),
				"the ignition cue the client plays is the one StandEntity sends");
		check(stand.contains("JojoMod.resLoc(\"" + RapierFire.RAPIER_EXTINGUISH.getPath() + "\")")
				&& RapierFire.RAPIER_EXTINGUISH.getNamespace().equals("jojo_ripples"),
				"the extinguish cue the client plays is the one StandEntity sends");
		String fire = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/RapierFire.java"));
		check(fire.contains("onLevelUnload(LevelEvent.Unload event)") && fire.contains("onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)")
				&& count(fire, "forget();") == 2 && fire.contains("onLeave(EntityLeaveLevelEvent event)")
				&& fire.contains("STATES.remove(event.getEntity().getId())"),
				"the blades are forgotten on unload, on logging out and when a Stand leaves");
		check(count(fire, "irisShaderPackInUse()") == 1 && fire.contains("public static void onClientTick(ClientTickEvent.Post event)"),
				"the shader pack is read once a tick, not every frame");
	}

	private static void verifyBladePoints() {
		float[] points = new float[RapierFlames.POINTS * 3];
		float scale = RapierFlames.bladePoints(new Matrix4f(), points, 0);
		check(near(scale, 1.0F), "an unscaled blade has scale one: " + scale);
		check(near(points[2], RapierFlames.BLADE_FROM / 16.0F) && near(points[points.length - 1], RapierFlames.BLADE_TO / 16.0F),
				"the flames run from past the guard to the tip along the blade");
		for (int i = 0; i < RapierFlames.POINTS; i++) {
			check(points[i * 3] == 0.0F && points[i * 3 + 1] == 0.0F, "the flames stand on the blade's line");
		}
		float[] big = new float[RapierFlames.POINTS * 3 + 6];
		float bigScale = RapierFlames.bladePoints(new Matrix4f().translate(1.0F, 2.0F, 3.0F).scale(2.0F), big, 6);
		check(near(bigScale, 2.0F), "a Stand drawn twice as large has twice the blade: " + bigScale);
		check(near(big[6], 1.0F) && near(big[7], 2.0F), "the pose places the points, written from the offset");
		check(big[0] == 0.0F, "nothing is written before the offset");
		check(RapierFlames.flameHeight(1.0F, 0, 1.0F, 1.0F) > RapierFlames.flameHeight(1.0F, RapierFlames.POINTS - 1, 1.0F, 1.0F),
				"the flame at the tip is shorter than the one by the guard");
		check(RapierFlames.flameHeight(1.0F, 0, 0.2F, 1.0F) < RapierFlames.flameHeight(1.0F, 0, 1.0F, 1.0F),
				"a dying flame is shorter");
		check(near(RapierFlames.flameHeight(2.0F, 0, 1.0F, 1.5F), RapierFlames.FLAME_HEIGHT * 2.0F * 1.5F),
				"the flame grows with the blade and its leap");
		check(RapierFlames.flameWidth(1.0F, 0.0F) < RapierFlames.flameWidth(1.0F, 1.0F), "a dying flame is narrower");
	}

	private static void verifyAxes() {
		float[] axes = new float[6];
		RapierFlames.axes(0.0F, 0.0F, -5.0F, 0.0F, 1.0F, 0.0F, axes);
		checkFrame(axes, 0.0F, 0.0F, -5.0F);
		check(near(axes[4], 1.0F), "a flame straight ahead rises straight up");
		check(near(axes[1], 0.0F), "and its width lies level");

		RapierFlames.axes(3.0F, 1.5F, -4.0F, 0.0F, 1.0F, 0.0F, axes);
		checkFrame(axes, 3.0F, 1.5F, -4.0F);
		check(axes[4] > 0.9F, "a flame above and aside still rises up: " + axes[4]);

		// Looking down on the Stand from above, the flames keep pointing the same way as it passes beneath.
		float[] previous = null;
		float worst = 0.0F;
		for (int i = -40; i <= 40; i++) {
			float x = i * 0.01F;
			RapierFlames.axes(x, -5.0F, 0.02F, 0.0F, 0.0F, -1.0F, axes);
			checkFrame(axes, x, -5.0F, 0.02F);
			if (previous != null) {
				float dot = axes[3] * previous[3] + axes[4] * previous[4] + axes[5] * previous[5];
				worst = Math.max(worst, (float) Math.toDegrees(Math.acos(Math.min(1.0F, dot))));
			}
			previous = axes.clone();
		}
		check(worst < 20.0F, "a flame passing beneath the camera turns smoothly, at most " + worst + " degrees a step");

		float[] sweep = null;
		float sweepWorst = 0.0F;
		for (int degrees = 0; degrees <= 90; degrees++) {
			// the camera looks down at the flame, lower and lower until straight down
			double angle = Math.toRadians(degrees);
			float y = (float) -Math.sin(angle) * 5.0F;
			float z = (float) -Math.cos(angle) * 5.0F;
			RapierFlames.axes(0.3F, y, z, 0.0F, (float) Math.cos(angle), (float) -Math.sin(angle), axes);
			checkFrame(axes, 0.3F, y, z);
			if (sweep != null) {
				float dot = axes[3] * sweep[3] + axes[4] * sweep[4] + axes[5] * sweep[5];
				sweepWorst = Math.max(sweepWorst, (float) Math.toDegrees(Math.acos(Math.min(1.0F, dot))));
			}
			sweep = axes.clone();
		}
		check(sweepWorst < 20.0F, "a camera turning from level to straight down turns the flames smoothly: " + sweepWorst);

		RapierFlames.axes(0.0F, -5.0F, 0.0F, 0.0F, -1.0F, 0.0F, axes);
		checkFrame(axes, 0.0F, -5.0F, 0.0F);
	}

	private static void checkFrame(float[] axes, float x, float y, float z) {
		float length = (float) Math.sqrt(x * x + y * y + z * z);
		float right = (float) Math.sqrt(axes[0] * axes[0] + axes[1] * axes[1] + axes[2] * axes[2]);
		float up = (float) Math.sqrt(axes[3] * axes[3] + axes[4] * axes[4] + axes[5] * axes[5]);
		check(near(right, 1.0F) && near(up, 1.0F), "right and up are unit length: " + Arrays.toString(axes));
		check(Math.abs(axes[0] * axes[3] + axes[1] * axes[4] + axes[2] * axes[5]) < 1.0E-3F, "right and up are square");
		check(Math.abs((axes[0] * x + axes[1] * y + axes[2] * z) / length) < 1.0E-3F
				&& Math.abs((axes[3] * x + axes[4] * y + axes[5] * z) / length) < 1.0E-3F,
				"the quad faces the camera: " + Arrays.toString(axes));
	}

	private static void verifyCorners() {
		float[] axes = {1.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F};
		float[] corners = new float[12];
		RapierFlames.flameCorners(2.0F, 3.0F, -4.0F, 0.4F, 1.0F, axes, corners);
		check(near(corners[1], 3.0F - RapierFlames.FOOT) && near(corners[4], 3.0F - RapierFlames.FOOT),
				"the flame's foot lies below the blade, so the fire wraps it");
		check(near(corners[7], 4.0F - RapierFlames.FOOT) && near(corners[10], 4.0F - RapierFlames.FOOT),
				"its tip lies above by the rest of its height");
		check(near(corners[3] - corners[0], 0.4F) && near(corners[6] - corners[9], 0.4F), "it is as wide as asked, foot and tip");
		check(near((corners[0] + corners[3]) * 0.5F, 2.0F) && corners[2] == -4.0F && corners[11] == -4.0F,
				"it stands centred on the point, in the camera-facing plane");
	}

	private static void verifySort() {
		Random random = new Random(7);
		int count = 40;
		float[] points = new float[count * 3];
		for (int i = 0; i < points.length; i++) {
			points[i] = random.nextFloat() * 20.0F - 10.0F;
		}
		int[] order = new int[count];
		float[] distance = new float[count];
		RapierFlames.sortFarToNear(points, count, order, distance);
		boolean[] seen = new boolean[count];
		float last = Float.MAX_VALUE;
		boolean farFirst = true;
		for (int i = 0; i < count; i++) {
			seen[order[i]] = true;
			int at = order[i] * 3;
			float d = points[at] * points[at] + points[at + 1] * points[at + 1] + points[at + 2] * points[at + 2];
			farFirst &= d <= last;
			last = d;
		}
		boolean all = true;
		for (boolean flame : seen) {
			all &= flame;
		}
		check(all, "every flame is drawn once");
		check(farFirst, "the flames are drawn farthest first, each blending over those behind it");
	}

	private static void verifyCapacity() {
		RapierFlames.clearForTest();
		Matrix4f pose = new Matrix4f().translate(0.0F, 0.0F, -3.0F);
		for (int i = 0; i < RapierFlames.MAX_BLADES; i++) {
			check(RapierFlames.add(pose, i, 1.0F, 1.0F), "a frame takes blades up to its room");
		}
		check(!RapierFlames.add(pose, 99, 1.0F, 1.0F), "a full frame refuses a blade, which keeps its sprites");
		check(RapierFlames.bladesForTest() == RapierFlames.MAX_BLADES, "the frame holds no more than its room");
		RapierFlames.clearForTest();
		check(RapierFlames.add(pose, 1, 0.0F, 1.0F) && RapierFlames.bladesForTest() == 0,
				"a blade with no flame takes no room");
		RapierFlames.clearForTest();
	}

	private static int count(String text, String part) {
		int count = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			count++;
		}
		return count;
	}

	private static boolean near(float a, float b) {
		return Math.abs(a - b) < 1.0E-4F;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
