package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SkillBarExtraRow;

/**
 * Which rim a slot of the HUD's skill bar shows in the R775 look (the classic one keeps ROTP's hotbar sprites and flat
 * fills), and the bar's two pulses. Kept free of client classes for the tests.
 */
public final class SkillBarFrames {
	/** The held-ready rim is lit every other beat. */
	public static final long HELD_PULSE_MILLIS = 300L;
	/** While the bar selects, the chosen slot's gold goes down and up again in these steps of brightness. */
	public static final float CHOSEN_PULSE_TICKS = 20.0F;
	private static final int[] CHOSEN_PULSE_LIGHT = { 0xFF, 0xE0, 0xC4, 0xE0 };

	private SkillBarFrames() {}

	/**
	 * Whether a slot is drawn pressed: its ability took the press (a click just made, a hold begun), or its key is down,
	 * whatever the skill does then.
	 *
	 * @param oneSlot false for a key with a slot for its click and one for its hold: only the press taken tells which
	 */
	public static boolean pressed(boolean taken, boolean keyDown, boolean oneSlot) {
		return taken || keyDown && oneSlot;
	}

	/** A slot's rim: a locked slot's first, then what it is doing, then whether it can be used now; null at rest. */
	@Nullable
	public static SkillSprite rim(boolean locked, boolean heldReady, boolean pressed, boolean recalled, boolean active,
			boolean usable, boolean lit) {
		if (locked) {
			return SkillSprite.LOCKED;
		}
		if (heldReady) {
			return lit ? SkillSprite.HELD_LIT : SkillSprite.HELD;
		}
		if (pressed) {
			return SkillSprite.PRESSED;
		}
		if (recalled) {
			return SkillSprite.RECALLED;
		}
		if (active) {
			return SkillSprite.ACTIVE;
		}
		return usable ? null : SkillSprite.UNUSABLE;
	}

	/** Whether a slot of an add-on's row is drawn usable: one that cools says so by its icon's grey rows alone, one that goes on is lit. */
	public static boolean extraSlotUsable(SkillBarExtraRow.Slot slot) {
		return slot.usable() || slot.cooldown() > 0 || slot.timeLeft() > 0;
	}

	/** The rim of a slot of an add-on's row, null at rest. */
	@Nullable
	public static SkillSprite extraRim(SkillBarExtraRow.Slot slot, boolean pressed) {
		return rim(false, false, pressed, false, slot.timeLeft() > 0, extraSlotUsable(slot), false);
	}

	/** Two slots share the frame between them: the rim of one that does something lies over that of one that cannot. */
	public static boolean liesOver(SkillSprite rim) {
		return rim != SkillSprite.LOCKED && rim != SkillSprite.UNUSABLE;
	}

	/** What the chosen slot's gold frame hides of its rim, as it is drawn over that frame; null for nothing. */
	@Nullable
	public static SkillSprite overChosen(@Nullable SkillSprite rim) {
		if (rim == SkillSprite.HELD || rim == SkillSprite.HELD_LIT) {
			return rim;
		}
		return rim == SkillSprite.ACTIVE ? SkillSprite.LAMP_ACTIVE : rim == SkillSprite.RECALLED ? SkillSprite.LAMP_RECALLED : null;
	}

	/** The chosen frame's ARGB tint this many ticks after the bar began to select. */
	public static int chosenPulse(float ticks) {
		int step = (int) Math.floor(ticks * CHOSEN_PULSE_LIGHT.length / CHOSEN_PULSE_TICKS);
		return 0xFF000000 | CHOSEN_PULSE_LIGHT[Math.floorMod(step, CHOSEN_PULSE_LIGHT.length)] * 0x010101;
	}

	/** Whether the held-ready rim is lit at this time. */
	public static boolean heldLit(long millis) {
		return millis / HELD_PULSE_MILLIS % 2 == 1;
	}
}
