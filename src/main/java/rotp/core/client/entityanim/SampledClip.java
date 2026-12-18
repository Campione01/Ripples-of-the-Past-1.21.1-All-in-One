package rotp.core.client.entityanim;

import org.joml.Vector3f;

import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;

/**
 * A clip read once into samples and played by blending the two samples around the time, for a Stand drawn on a screen
 * (the Stand info screen's idle). A frame allocates nothing: the clip itself would refill its pose map and evaluate its
 * Molang every frame. The time goes through the clip's own clock, its speed and its loop, as the world plays an idle;
 * there is no look, so the Molang head queries read 0.
 */
public final class SampledClip {
	/** Samples per clip second; a straight blend between two of them reads as the clip's curve. */
	public static final int SAMPLES_PER_SECOND = 40;
	/**
	 * At most this many samples, a minute at the full rate: a resource pack's idle can claim any animation_length, and a
	 * longer one is read more sparsely instead of filling the heap when the screen opens.
	 */
	static final int MAX_SAMPLES = SAMPLES_PER_SECOND * 60;
	private static final int FLOATS_PER_PART = 9;

	private final RotpAnimDefinition.ClipClock clock;
	private final float length;
	private final float rate;
	private final float[][] samples;
	private final ModelPartFrame[] parts;
	private final AnimFramePose pose = new AnimFramePose();

	private SampledClip(RotpAnimDefinition clip) {
		clock = clip.clock;
		length = clip.lengthInSeconds > 0 && Float.isFinite(clip.lengthInSeconds) ? clip.lengthInSeconds : 0;
		rate = length > 0 ? Math.min(SAMPLES_PER_SECOND, MAX_SAMPLES / length) : SAMPLES_PER_SECOND;
		samples = new float[(int) Math.ceil(length * rate) + 1][];
		AnimFramePose scratch = new AnimFramePose();
		Vector3f lerpTarget = new Vector3f();
		String[] bones = null;
		for (int i = 0; i < samples.length; i++) {
			AnimFramePose frame = clip.calcAnimPose(null, null, sampleTime(i), 1, scratch, lerpTarget);
			if (bones == null) {
				bones = frame.pose.keySet().toArray(String[]::new);
			}
			float[] sample = new float[bones.length * FLOATS_PER_PART];
			for (int part = 0; part < bones.length; part++) {
				ModelPartFrame bone = frame.getIfPresent(bones[part]);
				if (bone != null) {
					read(bone.positionOffset, sample, part * FLOATS_PER_PART);
					read(bone.rotationOffset, sample, part * FLOATS_PER_PART + 3);
					read(bone.scaleOffset, sample, part * FLOATS_PER_PART + 6);
				}
			}
			samples[i] = sample;
		}
		parts = new ModelPartFrame[bones.length];
		for (int part = 0; part < bones.length; part++) {
			parts[part] = pose.getForModelPart(bones[part]);
		}
		blend(samples[0], samples[0], 0);
	}

	public static SampledClip of(RotpAnimDefinition clip) {
		return new SampledClip(clip);
	}

	/** The clip's pose this many ticks after it started; the same pose object every time, refilled. */
	public AnimFramePose at(float ticks) {
		float seconds = Math.min(length, Math.max(0, clock.seconds(ticks)));
		int last = samples.length - 1;
		int from = Math.min((int) (seconds * rate), Math.max(0, last - 1));
		int to = Math.min(from + 1, last);
		float start = sampleTime(from);
		float span = sampleTime(to) - start;
		float weight = span > 0 ? Math.min(1, Math.max(0, (seconds - start) / span)) : 0;
		blend(samples[from], samples[to], weight);
		return pose;
	}

	private float sampleTime(int sample) {
		return Math.min(sample / rate, length);
	}

	int sampleCount() {
		return samples.length;
	}

	private void blend(float[] from, float[] to, float weight) {
		for (int part = 0; part < parts.length; part++) {
			int i = part * FLOATS_PER_PART;
			ModelPartFrame frame = parts[part];
			write(frame.positionOffset, from, to, i, weight);
			write(frame.rotationOffset, from, to, i + 3, weight);
			write(frame.scaleOffset, from, to, i + 6, weight);
		}
	}

	private static void read(Vector3f vec, float[] sample, int i) {
		sample[i] = vec.x;
		sample[i + 1] = vec.y;
		sample[i + 2] = vec.z;
	}

	private static void write(Vector3f vec, float[] from, float[] to, int i, float weight) {
		vec.set(from[i] + (to[i] - from[i]) * weight,
				from[i + 1] + (to[i + 1] - from[i + 1]) * weight,
				from[i + 2] + (to[i + 2] - from[i + 2]) * weight);
	}
}
