package rotp.core.config.client.screen;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.UiStyle;
import rotp.core.core.JojoMod;

/**
 * Which settings screen opens: under the classic look the official one, from every place that opens the settings (the
 * JoJo menu's tabs, the mod list, the Options screen's button) on the tab asked for.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ConfigLook {
	private ConfigLook() {}

	public static boolean classic() {
		return ClientModSettings.getInstance() != null && ClientModSettings.getSettingsReadOnly().uiStyle == UiStyle.CLASSIC;
	}

	@SubscribeEvent
	public static void openTheLooksScreen(ScreenEvent.Opening event) {
		if (event.getNewScreen() instanceof ModConfigScreen settings && classic()) {
			event.setNewScreen(ClassicConfigScreen.of(settings.lastScreen(), settings.page()));
		}
	}
}
