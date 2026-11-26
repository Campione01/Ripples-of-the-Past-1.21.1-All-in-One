package rotp.core.client.ui.hud_power;

public class WindupIndicator {
	/** R773 FE redo: the fill under the minimum, where letting go (or being interrupted) starts nothing. */
	public static final int BELOW_MINIMUM_TINT = 0xFFFF5555;
	/** R773 FE redo: the full-charge flash of a charge that earns Temporary Cancel, gold as the HUD's temporal marks. */
	public static final int TEMPORARY_CANCEL_FLASH_RGB = 0xFFD24A;
	public static final int PLAIN_FLASH_RGB = 0xFFFFFF;

	public float value;
	public float maxValue;
	/** The value from which letting go already succeeds (a time stop's minimum charge), marked on the fill; none at or below 0. */
	public float minValue = -1;
	/** A full charge earns Temporary Cancel (a time stop with suspensions on), so the full-charge flash is gold. */
	public boolean fullUnlocksTemporaryCancel;

	public void copyFrom(WindupIndicator src) {
		this.value = src.value;
		this.maxValue = src.maxValue;
		this.minValue = src.minValue;
		this.fullUnlocksTemporaryCancel = src.fullUnlocksTemporaryCancel;
	}

	/** The share of the full value at the mark, or -1 where there is none. */
	public float markRatio() {
		return maxValue > 0 && minValue > 0 && minValue < maxValue ? minValue / maxValue : -1;
	}

	/** Whether the fill at this share is still short of the mark: drawn red. */
	public boolean belowMinimum(float ratio) {
		float mark = markRatio();
		return mark > 0 && ratio < mark;
	}

	/** The colour of the full-charge flash, without its alpha. */
	public int flashRgb() {
		return fullUnlocksTemporaryCancel ? TEMPORARY_CANCEL_FLASH_RGB : PLAIN_FLASH_RGB;
	}

	/** The crosshair fill's height, in a crosshair icon of the given height, at this share of the full value. */
	public static float fillHeight(float ratio, float iconHeight) {
		return ratio >= 1 ? iconHeight : 3 + (iconHeight - 6) * ratio;
	}
}
