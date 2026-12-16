package rotp.core.client.ui;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.UiStyle;

/**
 * The classic look (ClientModSettings.uiStyle CLASSIC): a screen the official Ripples of the Past for NeoForge 1.21.1
 * also has is drawn as that version draws it (0.4, StandoByte), its textures, sizes and places included. Behaviour fixes
 * hold in both looks; a screen the official version does not have keeps this port's look.
 */
public final class ClassicLook {
	private ClassicLook() {}

	public static boolean on() {
		return ClientModSettings.getInstance() != null && ClientModSettings.getSettingsReadOnly().uiStyle == UiStyle.CLASSIC;
	}
}
