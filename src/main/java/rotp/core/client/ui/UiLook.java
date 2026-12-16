package rotp.core.client.ui;

/**
 * The look of the surfaces R775 restyled (the bars, the ability wheel, the skill bar, the control and skill screens'
 * slots): their v1 art, or ROTP's own art and places, kept as the classic style (owner 12-15). Only the look differs;
 * what the surfaces do is the same in both. Pure, so that the layout tests can name either.
 */
public enum UiLook {
	NEW, CLASSIC;

	/** What a new install shows. */
	public static final UiLook DEFAULT = NEW;

	/** The player's choice ({@code ClientModSettings.uiStyle}). */
	public static UiLook current() {
		return DEFAULT;
	}

	public static boolean classic() {
		return current() == CLASSIC;
	}
}
