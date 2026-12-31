package rotp.core.client.input;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The bars of skills the local player can have shown, and the choice of one of them. Client side, on the client's thread. */
public final class SkillBarChoices {
	/** No bar at all. */
	public static final Choice NONE = new Choice(null, null);

	/** The bar of a power the player holds, by its class and type; both null for {@link #NONE}. */
	public record Choice(@Nullable PowerClass<?> powerClass, @Nullable ResourceLocation powerType) {}

	private SkillBarChoices() {}

	/** The Stand's bar, that of the other power and, last, {@link #NONE}; only that one for a player who holds no power. */
	public static List<Choice> all() {
		List<Choice> choices = new ArrayList<>();
		Player player = Minecraft.getInstance().player;
		// a spectator held at zero has one fixed bar
		if (player != null && !ZeroingSpectatorAccess.isRestricted(player)) {
			for (PowerClass<?> powerClass : PowerClass.values()) {
				Power<?> power = ClientPowerCache.getPower(powerClass);
				if (power != null && power.hasPower()) {
					choices.add(new Choice(powerClass, power.getPowerType().getId()));
				}
			}
		}
		choices.add(NONE);
		return choices;
	}

	/** The one of {@link #all} that is shown now. */
	public static Choice shown() {
		InputHandler input = InputHandler.getInstance();
		PowerClass<?> bar = BarWheelRules.shownBar(input.getStandHud(), input.isOwnStandOut());
		return all().stream().filter(choice -> choice.powerClass() == bar).findFirst().orElse(NONE);
	}

	/** The power whose bar this is; null for {@link #NONE} and for a power the player no longer holds. */
	@Nullable
	public static Power<?> power(Choice choice) {
		Power<?> power = choice.powerClass() != null ? ClientPowerCache.getPower(choice.powerClass()) : null;
		return power != null && power.hasPower() && power.getPowerType().getId().equals(choice.powerType()) ? power : null;
	}

	/**
	 * Shows this bar, from its first group of skills, or as it is when it is the open one; the Stand stays where it is.
	 *
	 * @return false, with no bar changed, for the bar that is open already and for one the player no longer has
	 */
	public static boolean choose(Choice choice) {
		SkillBarHiding.show();
		if (choice.equals(shown()) || !all().contains(choice)) {
			return false;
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
