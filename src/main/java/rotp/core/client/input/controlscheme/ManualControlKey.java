package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.client.input.controlscheme.ClientControlScheme.MoveGroup;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.OnKeyPress;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.chat.Component;

/** Client only: the player's key for manual control, for a text that names it by {@link MovesetBuilder#MANUAL_CONTROL_KEY_NAME}. */
public final class ManualControlKey {
	private ManualControlKey() {}

	/** As the controls screen writes the key; without a Stand it is the default one. */
	public static Component displayName() {
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		ClientInputBind input = input(power != null && power.hasPower() ? AllControlSchemes.getForPowerType(power.getPowerType()) : null);
		ClientKey key = input.getKey();
		return PowerHudControlsElement.getKeyName(key, key.keyName(), input.getInputModifier());
	}

	/** The key the player has given the move before the Stand's own; one that only selects the move does not count. Always has a key. */
	static ClientInputBind input(@Nullable ClientControlScheme stand) {
		ClientInputBind standsOwn = null;
		if (stand != null) {
			for (MoveGroup group : stand.moveGroups.values()) {
				for (Bind bind : group.binds) {
					if (!bind.ability.abilityName().equals(MovesetBuilder.MANUAL_CONTROL) || bind.input == null || bind.input.getKey() == null) {
						continue;
					}
					if (bind.custom && bind.onKeyPress == OnKeyPress.PERFORM) {
						return bind.input;
					}
					if (!bind.custom && standsOwn == null) {
						standsOwn = bind.input;
					}
				}
			}
		}
		return standsOwn != null ? standsOwn : ClientInputBind.toClientInput(MovesetBuilder.DEFAULT_MANUAL_CONTROL_INPUT);
	}
}
