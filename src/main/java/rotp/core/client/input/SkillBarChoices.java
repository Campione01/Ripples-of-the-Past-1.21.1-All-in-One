package rotp.core.client.input;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.BarWheelRules.Choice;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/** The bars of skills the local player can have shown, and the choice of one of them. Client side, on the client's thread. */
public final class SkillBarChoices {
	private SkillBarChoices() {}

	/** {@link BarWheelRules#choices} of the player; only {@link BarWheelRules#NONE} for one who holds no power. */
	public static List<Choice> all() {
		return hasFixedBar() ? List.of(BarWheelRules.NONE) : BarWheelRules.choices(stand(), others());
	}

	/** The one of {@link #all} that is shown now. */
	public static Choice shown() {
		InputHandler input = InputHandler.getInstance();
		return hasFixedBar() ? BarWheelRules.NONE
				: BarWheelRules.shown(input.getStandHud(), input.isOwnStandOut(), stand(), others());
	}

	/** {@link BarWheelRules#power} of the player. */
	@Nullable
	public static Power<?> power(Choice choice) {
		return BarWheelRules.power(choice, stand(), others());
	}

	/** Nobody to choose for, or a spectator held at zero. */
	private static boolean hasFixedBar() {
		Player player = Minecraft.getInstance().player;
		return player == null || ZeroingSpectatorAccess.isRestricted(player);
	}

	@Nullable
	private static StandPower stand() {
		return ClientPowerCache.getPower(PowerClass.STAND);
	}

	@Nullable
	private static PlayerPower others() {
		return ClientPowerCache.getPower(PowerClass.PLAYER_POWER);
	}

	/**
	 * Shows this bar, from its first group of skills, or as it is when it is the open one; the Stand stays where it is. A
	 * power beside the Stand becomes the chosen one of them, on the server too, and stays it once its bar is closed.
	 *
	 * @return false, with no bar changed, for the bar that is open already and for one the player no longer has
	 */
	public static boolean choose(Choice choice) {
		SkillBarHiding.show();
		if (choice.equals(shown()) || !all().contains(choice)) {
			return false;
		}
		if (power(choice) instanceof PlayerPower chosen) {
			chosen.choosePower(chosen.getPowerType());
			// its moves count from this press on, not from the next frame
			ClientPowerCache.refreshPower(chosen.root());
		}
		InputHandler input = InputHandler.getInstance();
		input.setStandHud(BarWheelRules.hudAfterChoice(input.getStandHud(), choice.powerClass(), input.isOwnStandOut()));
		ClientControlScheme controls = input.getActiveControlScheme();
		if (controls != null) {
			controls.resetToFirstGroup();
		}
		return true;
	}

	/** The number key a key of the keyboard is, 0 for the first, as on the skill wheel; -1 for any other key. */
	public static int numberKey(int keyCode, int scanCode) {
		return InputHandler.getInstance().hotbarNumberKey(keyCode == InputConstants.UNKNOWN.getValue()
				? ClientKey.make(InputConstants.Type.SCANCODE, scanCode) : ClientKey.make(InputConstants.Type.KEYSYM, keyCode));
	}
}
