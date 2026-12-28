package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.client.input.controlscheme.ClientControlScheme.MoveGroup;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.impl.stands.StandInitCrazyDiamond;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.OnKeyPress;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.chat.Component;

/** Client only: the player's key for a move of his Stand, for a text that names it ({@link MovesetBuilder#MANUAL_CONTROL_KEY_NAME}, {@link StandInitCrazyDiamond#UNCRAFT_KEY_NAME}). */
public final class StandMoveKey {
	private StandMoveKey() {}

	public static Component manualControl() {
		return displayName(MovesetBuilder.MANUAL_CONTROL, MovesetBuilder.DEFAULT_MANUAL_CONTROL_INPUT);
	}

	public static Component uncraft() {
		return displayName(StandInitCrazyDiamond.UNCRAFT, StandInitCrazyDiamond.DEFAULT_UNCRAFT_INPUT);
	}

	/** As the controls screen writes the key; without the Stand it is the default one. */
	private static Component displayName(String move, InputKey defaultInput) {
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		ClientInputBind input = input(power != null && power.hasPower() ? AllControlSchemes.getForPowerType(power.getPowerType()) : null,
				move, defaultInput);
		ClientKey key = input.getKey();
		return PowerHudControlsElement.getKeyName(key, key.keyName(), input.getInputModifier());
	}

	/** The key the player has given the move before the Stand's own; one that only selects the move does not count. Always has a key. */
	static ClientInputBind input(@Nullable ClientControlScheme stand, String move, InputKey defaultInput) {
		ClientInputBind standsOwn = null;
		if (stand != null) {
			for (MoveGroup group : stand.moveGroups.values()) {
				for (Bind bind : group.binds) {
					if (!bind.ability.abilityName().equals(move) || bind.input == null || bind.input.getKey() == null) {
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
		return standsOwn != null ? standsOwn : ClientInputBind.toClientInput(defaultInput);
	}
}
