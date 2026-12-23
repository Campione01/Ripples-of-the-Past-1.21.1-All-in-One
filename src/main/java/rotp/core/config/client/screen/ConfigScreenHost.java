package rotp.core.config.client.screen;

import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import rotp.core.api.client.AddonSettingsPages;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.CoreConfigPresets;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.StandConfigBindings;

/** What the rows ask of the screen they are on. */
public interface ConfigScreenHost {
	ConfigStore store();

	/** The Stands whose cards take their rows off the Client and the Gameplay page (StandConfigBindings), the client's and the server's. */
	StandConfigBindings.Stands stands();

	Font font();

	/** @deprecated the classic look is now its own screen (ClassicConfigScreen); use {@link ConfigLook#classic()}. */
	@Deprecated
	default boolean classic() {
		return ConfigLook.classic();
	}

	boolean editable();

	/** Whether this row can be changed now: a Stand card's client rows can where the server's cannot. */
	boolean editable(String key);

	void showTooltip(List<Component> lines);

	/** The screen's hover box, which a row's small text offers its lines to. */
	HoverTip hoverTip();

	/** Milliseconds since the store last refused this setting, or -1. */
	long refusalAge(String key);

	void openList(ConfigEntry entry);

	/** A typed value the setting cannot take: it was never sent, and the player is told why. */
	void typedValueRejected(ConfigEntry entry);

	void rowsChanged();

	/** Opens the HUD layout page, which a search on this one found. */
	void openHudLayout();

	/** Opens an add-on's own page from its row; the page comes back to this screen. */
	void openPage(AddonSettingsPages.Page page);

	void confirmResetKeys(Component title, List<String> keys);

	void confirmPreset(CoreConfigPresets.Preset preset);

	void confirmPresetDefaults();
}
