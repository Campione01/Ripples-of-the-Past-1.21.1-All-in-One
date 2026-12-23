package rotp.core.client.ui.hud_power;

/**
 * What a HUD bar's value did over the last client ticks, for the number beside it (its fading out, in the classic look its
 * tone too): whether it rises, whether it has just dropped, and how long it has been still. Ticked once per unpaused client
 * tick with the bar's ratio.
 */
public final class BarMotion {
	/** A rise of more than this share of the bar in a tick counts as regenerating. */
	public static final float REGEN_STEP = 0.0005F;
	/** After a drop the place where it began stays this long, then closes on the value in the next {@link #GHOST_CLOSE_TICKS}. */
	public static final int GHOST_HOLD_TICKS = 2;
	public static final int GHOST_CLOSE_TICKS = 6;
	private static final int STILL_CAP = 1000;
	/** The flash after a try without energy: twice red, then dark, in this time each. */
	private static final int FLASHES = 2;
	private static final long FLASH_MILLIS = 230;
	private static final long FLASH_LIT_MILLIS = 140;
	private static final long FLASH_AGAIN_MILLIS = 1000;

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
		stillTicks = ratio == previous ? Math.min(stillTicks + 1, STILL_CAP) : 0;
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

	/** Ticks the value has been the same. */
	public int stillTicks() {
		return stillTicks;
	}

	/** Whether the flash that began so many milliseconds ago is over: two of {@link #FLASH_MILLIS}. */
	public static boolean flashOver(long millis) {
		return millis < 0 || millis >= FLASHES * FLASH_MILLIS;
	}

	/**
	 * Whether a bar's metal is red now, so many milliseconds after its flash began.
	 *
	 * @param goesOn whether the cause lasts: the two flashes come again every second
	 */
	public static boolean flashLit(long millis, boolean goesOn) {
		long at = goesOn ? Math.floorMod(millis, FLASH_AGAIN_MILLIS) : millis;
		return !flashOver(at) && at % FLASH_MILLIS < FLASH_LIT_MILLIS;
	}
}
