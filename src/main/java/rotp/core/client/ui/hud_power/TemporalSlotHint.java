package rotp.core.client.ui.hud_power;

import java.util.Locale;

import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;

/**
 * The line at a Stand hotbar, over its slots or in the classic look under them, while a fully charged Time Stop or Time
 * Erase session runs (R773 FE redo): the Temporary Cancels left while it is active (dimmed while the opening still locks
 * them), the time kept while it is suspended. It takes the place of the switch hint; with no such session, or no Temporary
 * Cancel left, the switch hint comes back. No client types, so that a smoke test can ask it.
 */
public final class TemporalSlotHint {
	public static final String CANCELS_LEFT = "ripples_hud.temporal.cancels_left";
	public static final String STORED = "ripples_hud.temporal.stored";

	public enum Kind { NONE, CANCELS_LEFT, STORED }

	/** value: the Temporary Cancels left, or the seconds kept with one decimal. */
	public record Hint(Kind kind, boolean dimmed, String value) {
		public static final Hint NONE = new Hint(Kind.NONE, false, "");

		public String translationKey() {
			return kind == Kind.STORED ? STORED : CANCELS_LEFT;
		}
	}

	private TemporalSlotHint() {}

	public static Hint of(Snapshot snapshot) {
		Phase phase = snapshot.phase();
		if (phase == Phase.SUSPENDED) {
			return new Hint(Kind.STORED, false, seconds(snapshot.storedDurationTicks()));
		}
		int left = snapshot.maxSuspensions() - snapshot.suspensionsUsed();
		if ((phase == Phase.OPENING || phase == Phase.ACTIVE) && left > 0) {
			return new Hint(Kind.CANCELS_LEFT, phase == Phase.OPENING, Integer.toString(left));
		}
		return Hint.NONE;
	}

	public static String seconds(int ticks) {
		return String.format(Locale.ROOT, "%.1f", Math.max(ticks, 0) / 20.0F);
	}

	/** The hint's colour: the text colour, at half its alpha while dimmed. */
	public static int colour(int textColor, boolean dimmed) {
		return dimmed ? (textColor & 0x00FFFFFF) | ((textColor >>> 25) << 24) : textColor;
	}
}
