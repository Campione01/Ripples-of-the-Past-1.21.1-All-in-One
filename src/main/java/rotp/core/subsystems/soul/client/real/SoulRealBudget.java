package rotp.core.subsystems.soul.client.real;

import java.util.Arrays;
import java.util.Locale;

import javax.annotation.Nullable;

import rotp.core.subsystems.soul.SoulRealLook;

/**
 * The realistic pass's GPU time against its budget (SoulRealLook.budgetMs): after {@link #OVER_FRAMES} measured frames
 * in a row over it the volume is marched a divisor coarser, up to {@link SoulRealLook#MAX_STEP} steps; after
 * {@link #UNDER_FRAMES} in a row under {@link #UNDER_SHARE} of it, a step finer again. It also keeps an episode's figures
 * (frames, mean, 95th percentile and highest GPU ms, the last frame's size and divisor) for one log line when the pass
 * goes idle, and for the F3 screen. No GL and no Minecraft class here.
 */
public final class SoulRealBudget {
	public static final int OVER_FRAMES = 30;
	public static final int UNDER_FRAMES = 120;
	public static final float UNDER_SHARE = 0.6F;
	// the episode's times in bins of 0.02 ms up to 20 ms (the last bin holds the rest)
	private static final float BIN_MS = 0.02F;
	private static final int BINS = 1000;

	private int step;
	private int over;
	private int under;
	private float lastMs = -1.0F;
	private final int[] bins = new int[BINS];
	private int frames;
	private double sum;
	private float max;
	private int width;
	private int height;
	private int divisor;

	public int step() {
		return step;
	}

	/** The last frame's GPU ms, -1 before any. */
	public float lastMs() {
		return lastMs;
	}

	public int frames() {
		return frames;
	}

	/**
	 * One measured frame: the pass's GPU ms at its frame size and the divisor it was marched at; true when the step
	 * changed (the time blend then starts again).
	 */
	public boolean measured(float ms, int frameWidth, int frameHeight, int frameDivisor) {
		lastMs = ms;
		width = frameWidth;
		height = frameHeight;
		divisor = frameDivisor;
		frames++;
		sum += ms;
		max = Math.max(max, ms);
		bins[Math.min(BINS - 1, Math.max(0, (int) (ms / BIN_MS)))]++;
		float budget = SoulRealLook.budgetMs(frameWidth, frameHeight);
		if (ms > budget) {
			over++;
			under = 0;
		}
		else if (ms < UNDER_SHARE * budget) {
			under++;
			over = 0;
		}
		else {
			over = 0;
			under = 0;
		}
		if (over >= OVER_FRAMES && step < SoulRealLook.MAX_STEP) {
			step++;
			over = 0;
			return true;
		}
		if (under >= UNDER_FRAMES && step > 0) {
			step--;
			under = 0;
			return true;
		}
		return false;
	}

	/** The episode's 95th percentile, from its bins (the upper edge of the bin it falls in). */
	public float p95() {
		int need = (int) Math.ceil(frames * 0.95);
		int seen = 0;
		for (int i = 0; i < BINS; i++) {
			seen += bins[i];
			if (seen >= need && need > 0) {
				return (i + 1) * BIN_MS;
			}
		}
		return 0.0F;
	}

	public float meanMs() {
		return frames == 0 ? 0.0F : (float) (sum / frames);
	}

	/** The episode's line (null with no frame measured), and a new episode begins; the step is kept. */
	@Nullable
	public String endEpisode() {
		if (frames == 0) {
			return null;
		}
		String line = String.format(Locale.ROOT,
				"Realistic soul clouds: %d frames, GPU %.2f ms mean, %.2f p95, %.2f max at %dx%d, volume 1/%d, step %d"
						+ " (budget %.2f ms)",
				frames, meanMs(), p95(), max, width, height, divisor, step, SoulRealLook.budgetMs(width, height));
		frames = 0;
		sum = 0.0;
		max = 0.0F;
		Arrays.fill(bins, 0);
		return line;
	}

	/** The F3 screen's line, with the souls drawn in this frame. */
	public String debugLine(int souls) {
		return String.format(Locale.ROOT, "Soul clouds: %d drawn, %.2f ms GPU (budget %.2f), volume 1/%d, step %d", souls,
				lastMs, SoulRealLook.budgetMs(width, height), divisor, step);
	}
}
