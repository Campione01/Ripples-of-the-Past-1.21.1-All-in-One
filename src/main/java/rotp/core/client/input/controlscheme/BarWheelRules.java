package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;

/**
 * The wheel that chooses which bar of skills is shown ({@link rotp.core.client.ui.BarSelectionWheel}): what the choice does to
 * the bars, and which entry the pointer is on. A choice only shows a bar: the Stand is neither called nor taken back by it.
 * Kept free of client classes so that a GameTest can check it.
 */
public final class BarWheelRules {
	private BarWheelRules() {}

	/**
	 * Whose bar is up, null for none.
	 *
	 * @param standOut the player's Stand is out, its arms alone too
	 */
	@Nullable
	public static PowerClass<?> shownBar(StandHud hud, boolean standOut) {
		return NoSummonStandType.standBarUp(hud, standOut) ? PowerClass.STAND : hud.toggle();
	}

	/**
	 * The bars after a choice: the same for the bar that is up already. A Stand's bar opened with the Stand out goes away with
	 * its recall, as one opened by the Stand HUD key does; none is none while the Stand is out too, until the next summon.
	 *
	 * @param chosen   whose bar, null for none
	 * @param standOut the player's Stand is out, its arms alone too
	 */
	public static StandHud hudAfterChoice(StandHud hud, @Nullable PowerClass<?> chosen, boolean standOut) {
		if (chosen == shownBar(hud, standOut)) {
			return hud;
		}
		if (chosen == null) {
			return new StandHud(null, standOut, false);
		}
		return chosen == PowerClass.STAND ? new StandHud(chosen, false, standOut) : new StandHud(chosen, hud.closedWhileOut(), false);
	}

	/**
	 * The entry at an offset from the wheel's centre, counted as {@link WheelRingRules#abilitySector} places them; -1 right on
	 * the centre and nearer to it than {@code hub}.
	 *
	 * @param xOffset at scale 1, as {@code yOffset}, which grows downwards
	 */
	public static int entryAt(double xOffset, double yOffset, int entries, double hub) {
		double distance = Math.hypot(xOffset, yOffset);
		if (distance == 0 || distance < hub) {
			return -1;
		}
		double clockwise = Math.atan2(xOffset, -yOffset);
		double counterClockwise = clockwise > 0 ? 2 * Math.PI - clockwise : -clockwise;
		return Math.min(entries - 1, (int) (entries * counterClockwise / (2 * Math.PI)));
	}

	/** The entry a scroll step goes to, round. */
	public static int step(int from, int entries, boolean backwards) {
		return Math.floorMod(from + (backwards ? -1 : 1), entries);
	}
}
