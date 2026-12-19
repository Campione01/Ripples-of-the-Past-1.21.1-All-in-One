package rotp.core.client.entityanim;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.client.entityanim.molang.animelement.AnimationChannelQuery;
import rotp.core.client.entityanim.molang.animelement.KeyframeQuery;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationChannel.Interpolations;

/**
 * Player feedback, R775 PFB-3: the Stand info screen's model stood still. It plays the Stand's idle now, read once into
 * samples (SampledClip): the samples give the clip's own pose at the clip's own time (its speed, its loop, its end), a
 * frame allocates nothing, and the screen's model takes its pose from them.
 */
public final class SampledClipSmokeTest {
	private static final float TOLERANCE = 1e-4F;

	private SampledClipSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Sampled clip smoke tests passed: the info screen's idle follows the clip's clock, loop and end, "
				+ "and a frame allocates nothing");
	}

	public static void run() {
		verifyALoopPlaysAsTheWorldPlaysIt();
		verifyAClipWithoutALoopHoldsItsEnd();
		verifyAFrameAllocatesNothing();
		verifyTheInfoScreenPlaysTheIdle();
		verifyALongIdleIsPlayedFromTheClip();
	}

	// R775 review F03: a resource pack's idle sets its own animation_length, and the screen read 40 samples per second
	// of it, an hour's idle as 144001 poses; an endless one overflowed the sample count
	private static void verifyALongIdleIsPlayedFromTheClip() {
		RotpAnimDefinition hour = new RotpAnimDefinition.Builder(3600)
				.addAnimation("body", channel(AnimationChannel.Targets.ROTATION, new float[] { 0, 0.5F, 1, 3600 },
						new float[][] { { 0, 0, 0 }, { 30, -15, 5 }, { -10, 20, 0 }, { 36, -18, 0 } }))
				.build();
		SampledClip played = SampledClip.of(hour);
		check(played.sampleCount() == 0, "an hour's idle is read into " + played.sampleCount() + " samples");
		check(played.at(0) == played.at(20), "an hour's idle refills one pose");
		for (float seconds : new float[] { 0, 0.25F, 0.5F, 0.8F, 900.25F, 3599, 3600 }) {
			same(pose(hour, seconds), played.at(seconds * 20), "an hour's idle at " + seconds + " s");
		}
		RotpAnimDefinition minute = new RotpAnimDefinition.Builder(SampledClip.MAX_SAMPLED_SECONDS)
				.addAnimation("body", channel(AnimationChannel.Targets.ROTATION,
						new float[] { 0, 60 }, new float[][] { { 0, 0, 0 }, { 30, 0, 0 } }))
				.build();
		check(SampledClip.of(minute).sampleCount() == 60 * SampledClip.SAMPLES_PER_SECOND + 1, "a minute's idle is still sampled");
		for (float length : new float[] { Float.POSITIVE_INFINITY, Float.NaN, -5 }) {
			RotpAnimDefinition odd = new RotpAnimDefinition.Builder(length)
					.addAnimation("body", channel(AnimationChannel.Targets.ROTATION,
							new float[] { 0, 1 }, new float[][] { { 10, 0, 0 }, { 20, 0, 0 } }))
					.build();
			SampledClip read = SampledClip.of(odd);
			check(read.sampleCount() == 1, "an idle " + length + " s long is read into " + read.sampleCount() + " samples");
			same(pose(odd, 0), read.at(100), "an idle " + length + " s long shows its first frame");
		}
	}

	private static void verifyALoopPlaysAsTheWorldPlaysIt() {
		RotpAnimDefinition clip = clip(true);
		check(clip.clock.speed == 1.5F, "the fixture's clip runs at 1.5: " + clip.clock.speed);
		SampledClip sampled = SampledClip.of(clip);
		for (float ticks = 0; ticks < 120; ticks += 0.37F) {
			same(world(clip, ticks), sampled.at(ticks), "looping clip at " + ticks + " ticks");
		}
		// 30 ticks at 1.5 are 2.25 s, past the 1 s clip: the loop from 0.25 s puts it at 0.75 s
		same(pose(clip, 0.75F), sampled.at(30), "the loop back");
		check(sampled.at(0) == sampled.at(30), "a frame hands out the same pose, refilled");
	}

	private static void verifyAClipWithoutALoopHoldsItsEnd() {
		RotpAnimDefinition clip = clip(false);
		SampledClip sampled = SampledClip.of(clip);
		for (float ticks = 0; ticks < 60; ticks += 0.53F) {
			same(world(clip, ticks), sampled.at(ticks), "clip without a loop at " + ticks + " ticks");
		}
		same(pose(clip, 1), sampled.at(400), "the end");
	}

	private static void verifyAFrameAllocatesNothing() {
		SampledClip sampled = SampledClip.of(clip(true));
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		check(threads.isThreadAllocatedMemorySupported(), "this JVM cannot count a thread's allocations");
		threads.setThreadAllocatedMemoryEnabled(true);
		int frames = 200_000;
		float sink = play(sampled, frames);
		long before = threads.getCurrentThreadAllocatedBytes();
		sink += play(sampled, frames);
		long allocated = threads.getCurrentThreadAllocatedBytes() - before;
		check(!Float.isNaN(sink), "the poses read as numbers");
		check(allocated < 4096, "the sampled idle allocates " + allocated + " bytes over " + frames + " frames");
	}

	private static float play(SampledClip sampled, int frames) {
		float sink = 0;
		for (int frame = 0; frame < frames; frame++) {
			sink += sampled.at(frame * 0.37F).getIfPresent("body").rotationOffset.x;
		}
		return sink;
	}

	private static void verifyTheInfoScreenPlaysTheIdle() {
		String screen = source("src/main/java/rotp/core/client/standskin/StandSkinsScreen.java");
		String info = screen.substring(screen.indexOf("private SampledClip infoIdle;"), screen.indexOf("public void renderAdditional("));
		check(info.contains("PreFrameEntityAnimCalc.getStandAnim(skin, StandEntityRenderer.IDLE_ANIM,"),
				"the info screen finds the idle as the world does, the skin's else its default skin's");
		check(info.contains("SampledClip.of(idle)") && info.contains("state.action.pose = idle.at(infoTicks);"),
				"the info screen's model takes its pose from the sampled idle");
		check(info.contains("infoTicks = ticks;"), "the info screen's idle runs on the screen's ticks");
		check(!info.contains("standType.getId(), 0,"), "the info screen's model is drawn at a fixed time");
		String renderer = source("src/main/java/rotp/core/client/entityrender/stand/StandEntityRenderer.java");
		check(renderer.contains("renderState.ageInTicks = ticks;"), "a menu's Stand sways its hair on the menu's ticks");
	}

	// a 1 s clip at speed 1.5, its keys on the samples' times, so a blend between two samples is the clip's own value
	private static RotpAnimDefinition clip(boolean looping) {
		RotpAnimDefinition.Builder builder = new RotpAnimDefinition.Builder(1);
		if (looping) {
			builder.looping(0.25F);
		}
		return builder
				.addAnimation("body", channel(AnimationChannel.Targets.ROTATION,
						new float[] { 0, 0.25F, 0.5F, 1 }, new float[][] { { 0, 0, 0 }, { 30, -15, 5 }, { -10, 20, 0 }, { 0, 0, 0 } }))
				.addAnimation("body", channel(AnimationChannel.Targets.POSITION,
						new float[] { 0, 0.5F, 1 }, new float[][] { { 0, 0, 0 }, { 1, 2, -3 }, { 0, -4, 0 } }))
				.addAnimation("head", channel(AnimationChannel.Targets.ROTATION,
						new float[] { 0, 0.75F, 1 }, new float[][] { { 5, 0, 0 }, { -25, 12, 0 }, { 5, 0, 0 } }))
				.addAnimation("left_arm", channel(AnimationChannel.Targets.SCALE,
						new float[] { 0, 0.5F, 1 }, new float[][] { { 1, 1, 1 }, { 1.5F, 0.5F, 2 }, { 1, 1, 1 } }))
				.addFieldValueKeyframe(RotpAnimDefinition.ClipClock.SPEED_KEY, "1.5", 0)
				.build();
	}

	private static AnimationChannelQuery channel(AnimationChannel.Target target, float[] times, float[][] values) {
		KeyframeQuery[] keyframes = new KeyframeQuery[values.length];
		for (int i = 0; i < values.length; i++) {
			keyframes[i] = KeyframeQuery.constant(new Vector3f(values[i][0], values[i][1], values[i][2]), times[i],
					Interpolations.LINEAR);
		}
		return new AnimationChannelQuery(target, keyframes);
	}

	// what the world draws for an idle this many ticks in (PreFrameEntityAnimCalc: getAnimTime, then calcAnimPose)
	private static AnimFramePose world(RotpAnimDefinition clip, float ticks) {
		return pose(clip, clip.getAnimTime(ticks));
	}

	private static AnimFramePose pose(RotpAnimDefinition clip, float seconds) {
		return clip.calcAnimPose(null, null, seconds, 1, new AnimFramePose(), new Vector3f());
	}

	private static void same(AnimFramePose expected, AnimFramePose actual, String where) {
		check(expected.pose.keySet().equals(actual.pose.keySet()),
				where + ": bones " + actual.pose.keySet() + ", the clip's " + expected.pose.keySet());
		for (Map.Entry<String, ModelPartFrame> bone : expected.pose.entrySet()) {
			ModelPartFrame want = bone.getValue();
			ModelPartFrame got = actual.getIfPresent(bone.getKey());
			close(want.positionOffset, got.positionOffset, where + ", " + bone.getKey() + " position");
			close(want.rotationOffset, got.rotationOffset, where + ", " + bone.getKey() + " rotation");
			close(want.scaleOffset, got.scaleOffset, where + ", " + bone.getKey() + " scale");
		}
	}

	private static void close(Vector3f want, Vector3f got, String what) {
		check(Math.abs(want.x - got.x) < TOLERANCE && Math.abs(want.y - got.y) < TOLERANCE && Math.abs(want.z - got.z) < TOLERANCE,
				what + ": " + got + ", the clip's " + want);
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new AssertionError("cannot read " + path, e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("SampledClipSmokeTest: " + message);
		}
	}
}
