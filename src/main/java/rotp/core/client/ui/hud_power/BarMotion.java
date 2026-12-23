package rotp.core.client.ui.hud_power;

/**
 * What a HUD bar's value did over the last client ticks, for the tone of the number beside it and its fading out: whether it
 * rises, whether it has just dropped, and how long it has been full and still. Ticked once per unpaused client tick with the
 * bar's ratio.
 */
public final class BarMotion {
	/** A rise of more than this share of the bar in a tick counts as regenerating. */
	public static final float REGEN_STEP = 0.0005F;
	/** After a drop the place where it began stays this long, then closes on the value in the next {@link #GHOST_CLOSE_TICKS}. */
	public static final int GHOST_HOLD_TICKS = 2;
	public static final int GHOST_CLOSE_TICKS = 6;
	private static final int STILL_CAP = 1000;

	private float ratio = -1;
	private float ghost = -1;
	private float ghostStep;
	private int ghostHold;
	private boolean rising;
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
		stillTicks = ratio >= 1 && ratio == previous ? Math.min(stillTicks + 1, STILL_CAP) : 0;
	}

	/** Forgets the value, for a bar whose power went away: the next tick starts from what it sees. */
	public void reset() {
		ratio = -1;
		ghost = -1;
		ghostHold = 0;
		rising = false;
		stillTicks = 0;
	}

	/** Whether the value has dropped within the last ticks and is still under where the drop began. */
	public boolean draining() {
		return ghost > ratio;
	}

	public boolean rising() {
		return rising;
	}

	/** Ticks the value has been full without a change. */
	public int stillTicks() {
		return stillTicks;
	}

	/** 1.16's highlight alpha in three steps (off, half, full), so the bar's metal pulses without fading through mush. */
	public static float alertStep(float highlightAlpha) {
		if (highlightAlpha <= 0.20F) {
			return 0;
		}
		return highlightAlpha <= 0.55F ? 0.5F : 1;
	}
}
