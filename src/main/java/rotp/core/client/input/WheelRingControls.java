package rotp.core.client.input;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SelectionWheelRings;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.ui.AbilitySelectionWheel;
import rotp.core.powersystem.Power;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.settings.KeyModifier;

/** The client's side of an add-on's ring of the selection wheel ({@link SelectionWheelRings}): its answer and its keys. */
public final class WheelRingControls {
	private WheelRingControls() {}

	/** The ring for the wheel open now, asked of the providers again; null for none. */
	@Nullable
	public static SelectionWheelRings.Active ring() {
		Player player = Minecraft.getInstance().player;
		InputHandler input = InputHandler.getInstance();
		if (player == null || input == null || player.isSpectator() || ZeroingSpectatorAccess.isRestricted(player)) {
			return null;
		}
		ClientControlScheme scheme = input.getActiveControlSchemeForHotbarOperation();
		Power<?> power = scheme != null && scheme.powerClassCosmetic != null ? ClientPowerCache.getPower(scheme.powerClassCosmetic) : null;
		return SelectionWheelRings.resolve(player, power);
	}

	/** The entry that the open wheel points at on an add-on's ring ({@link SelectionWheelRings#pointedAt}); null without either. */
	@Nullable
	public static ResourceLocation pointedAt() {
		return Minecraft.getInstance().screen instanceof AbilitySelectionWheel wheel ? wheel.ringEntryPointedAt() : null;
	}

	/**
	 * A key pressed while the pointer is on the ring, before the bar's own keys see it: a number key points at the place with
	 * that number, the bar's use key takes the entry as a click does. Whether the ring had the key.
	 */
	static boolean onPress(InputHandler input, ClientKey key, KeyModifier modifier) {
		if (InputHandler.inputsDisabled || !(Minecraft.getInstance().screen instanceof AbilitySelectionWheel wheel) || !wheel.isOnRing()) {
			return false;
		}
		int numberKey = input.hotbarNumberKey(key);
		if (numberKey >= 0) {
			wheel.pointAtRingNumber(numberKey + 1);
			return true;
		}
		if (wheel.abilities.useAbilityKey != null && wheel.abilities.useAbilityKey.keyMatches(key, modifier)) {
			wheel.takeRingEntry();
			return true;
		}
		return false;
	}
}
