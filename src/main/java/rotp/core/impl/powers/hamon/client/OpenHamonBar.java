package rotp.core.impl.powers.hamon.client;

import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.init.power.ModPlayerPowers;

/** Whether the bar the client's player has open is Hamon's. */
public final class OpenHamonBar {
	private OpenHamonBar() {}

	public static boolean isOpen() {
		InputHandler input = InputHandler.getInstance();
		ClientControlScheme open = input != null ? input.getActiveControlScheme() : null;
		return open != null && open == AllControlSchemes.getForPowerType(ModPlayerPowers.HAMON.get());
	}
}
