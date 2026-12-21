package rotp.core.client.ui.hud_power;

/**
 * Which R775 frame a slot of the HUD's skill bar shows (the default look; the classic one keeps ROTP's hotbar sprite and
 * flat fills), and the bar's two pulses. Kept free of client classes for the tests.
 */
public final class SkillBarFrames {
	/** The held-ready ring, its rim and corner pins lit every other beat: two frames of 4 ticks. */
	public static final long HELD_PULSE_MILLIS = 200L;
	/** The pick pulse on the picked slot's outline while the bar selects: 0xFF, 0xAA, 0x55, then off, in 10 ticks. */
	public static final float PICK_PULSE_TICKS = 10.0F;
	private static final int[] PICK_PULSE_ALPHA = { 0xFF, 0xAA, 0x55, 0 };

	private SkillBarFrames() {}

	/** A slot's 20 px frame: a locked slot's first, then what it is doing, then whether it can be used now. */
	public static SlotFrameAtlas.Frame slotFrame(boolean locked, boolean heldReady, boolean recalled, boolean usable, boolean cooling,
			boolean lit) {
		if (locked) {
			return SlotFrameAtlas.Frame.LOCKED;
		}
		if (heldReady) {
			return lit ? SlotFrameAtlas.Frame.HELD_LIT : SlotFrameAtlas.Frame.HELD;
		}
		if (recalled) {
			return SlotFrameAtlas.Frame.RECALLED;
		}
		if (!usable) {
			return SlotFrameAtlas.Frame.UNUSABLE;
		}
		return cooling ? SlotFrameAtlas.Frame.COOLDOWN : SlotFrameAtlas.Frame.NORMAL;
	}

	/** The picked slot's 22 px ring: green while held ready, the neutral one for an add-on's tint, else gold. */
	public static SlotFrameAtlas.Frame pickFrame(boolean heldReady, boolean tinted, boolean lit) {
		if (heldReady) {
			return lit ? SlotFrameAtlas.Frame.PICKED_HELD_LIT : SlotFrameAtlas.Frame.PICKED_HELD;
		}
		return tinted ? SlotFrameAtlas.Frame.PICKED_TINT : SlotFrameAtlas.Frame.PICKED;
	}

	/** The pick pulse's alpha this many ticks after the bar began to select. */
	public static int pickPulseAlpha(float ticks) {
		float phase = ticks % PICK_PULSE_TICKS;
		if (phase < 0) {
			phase += PICK_PULSE_TICKS;
		}
		int step = (int) (phase * PICK_PULSE_ALPHA.length / PICK_PULSE_TICKS);
		return PICK_PULSE_ALPHA[Math.min(step, PICK_PULSE_ALPHA.length - 1)];
	}

	/** Whether the held-ready rim and pins are lit at this time. */
	public static boolean heldLit(long millis) {
		return millis / HELD_PULSE_MILLIS % 2 == 1;
	}
}
