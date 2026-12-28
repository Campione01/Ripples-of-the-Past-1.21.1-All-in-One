package rotp.core.client.ui;

import javax.annotation.Nullable;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.UiStyle;

/**
 * The look of the surfaces R775 restyled (the bars, the ability wheel, the skill bar, the control and skill screens'
 * slots): their v1 art, or ROTP's own art and places, kept as the classic style (owner 12-15). Only the look differs;
 * what the surfaces do is the same in both. The layout tests name either look; only {@link #current()} reads the setting.
 */
public enum UiLook {
	NEW, CLASSIC;

	/** What a new install shows, and what shows before the client settings are loaded. */
	public static final UiLook DEFAULT = NEW;

	/** The player's choice ({@code ClientModSettings.uiStyle}). */
	public static UiLook current() {
		ClientModSettings settings = ClientModSettings.getInstance();
		return settings != null ? of(ClientModSettings.getSettingsReadOnly().uiStyle) : DEFAULT;
	}

	public static boolean classic() {
		return current() == CLASSIC;
	}

	public static UiLook of(@Nullable UiStyle style) {
		if (style == null) {
			return DEFAULT;
		}
		return switch (style) {
			case NEW -> NEW;
			case CLASSIC -> CLASSIC;
		};
	}
}
