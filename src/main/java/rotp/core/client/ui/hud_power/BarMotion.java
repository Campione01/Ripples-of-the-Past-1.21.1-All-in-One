package rotp.core.client.ui.hud_power;

/**
 * What a HUD bar's value did over the last client ticks, for its motion cues: the ghost of what a drop took, the regen
 * shimmer and bead, and how long the value has been full and still (the number beside the bar fades out after that).
 * Ticked once per unpaused client tick with the bar's ratio, so every cue steps on whole ticks and stops with the game.
 */
public final class BarMotion {
	/** A rise of more than this share of the bar in a tick counts as regenerating. */
	public static final float REGEN_STEP = 0.0005F;
	public static final int SHIMMER_FRAMES = 8;
	public static final int SHIMMER_FRAME_TICKS = 2;
	public static final int SHIMMER_CYCLE = SHIMMER_FRAMES * SHIMMER_FRAME_TICKS;
	public static final int BEAD_FRAME_TICKS = 4;
	/** A drop's ghost stays this long, then closes on the value in the next {@link #GHOST_CLOSE_TICKS}. */
	public static final int GHOST_HOLD_TICKS = 2;
	public static final int GHOST_CLOSE_TICKS = 6;
	public static final int SHEEN_FRAMES = 4;
	public static final int SHEEN_FRAME_TICKS = 5;
	private static final int STILL_CAP = 1000;

	private float ratio = -1;
	private float ghost = -1;
	private float ghostStep;
	private int ghostHold;
	private boolean rising;
	private int shimmerTick = -1;
	private int stillTicks;

	/** {@code breathing}: a Hamon user holding the breath, which shows as regenerating whatever the value does. */
	public void tick(float ratio, boolean breathing) {
		float previous = this.ratio;
		this.ratio = ratio;
		if (previous < 0) {
			return;
		}
		if (ratio < previous) {
			ghost = Math.max(ghost, previous);
			ghostStep = (ghost - ratio) / GHOST_CLOSE_TICKS;
			ghostHold = GHOST_HOLD_TICKS;
		}
		else if (ghost >= 0) {
			if (ghostHold > 0) {
				ghostHold--;
			}
			else {
				ghost -= ghostStep;
			}
			if (ghost <= ratio) {
				ghost = -1;
			}
		}
		rising = breathing || ratio - previous > REGEN_STEP;
		if (shimmerTick >= 0) {
			shimmerTick++;
			if (shimmerTick >= SHIMMER_CYCLE) {
				shimmerTick = rising ? 0 : -1;
			}
		}
		else if (rising) {
			shimmerTick = 0;
		}
		stillTicks = ratio >= 1 && ratio == previous ? Math.min(stillTicks + 1, STILL_CAP) : 0;
	}

	/** Forgets the value, for a bar whose power went away: the next tick starts from what it sees. */
	public void reset() {
		ratio = -1;
		ghost = -1;
		ghostHold = 0;
		rising = false;
		shimmerTick = -1;
		stillTicks = 0;
	}

	/** Where the ghost of the last drop ends (0..1), or -1 with none past the value. */
	public float ghost() {
		return ghost > ratio ? ghost : -1;
	}

	public boolean draining() {
		return ghost() >= 0;
	}

	public boolean rising() {
		return rising;
	}

	/** The shimmer's frame 0..7: it runs while the value rises and always finishes its sweep; -1 when it is not running. */
	public int shimmerFrame() {
		return shimmerTick >= 0 ? shimmerTick / SHIMMER_FRAME_TICKS : -1;
	}

	/** The bead at the fill's end while the value rises short of full: 0 white, 1 the fill's light tone; -1 none. */
	public int beadFrame() {
		return rising && ratio < 1 && shimmerTick >= 0 ? (shimmerTick / BEAD_FRAME_TICKS) % 2 : -1;
	}

	/** Ticks the value has been full without a change. */
	public int stillTicks() {
		return stillTicks;
	}

	/** 1.16's highlight alpha in three steps (off, half, full), so the alert rim pulses without fading through mush. */
	public static float alertStep(float highlightAlpha) {
		if (highlightAlpha <= 0.20F) {
			return 0;
		}
		return highlightAlpha <= 0.55F ? 0.5F : 1;
	}

	/** The resolve sheen's frame 0..3 at this unpaused tick. */
	public static int sheenFrame(int ticks) {
		return Math.floorMod(ticks / SHEEN_FRAME_TICKS, SHEEN_FRAMES);
	}
}
