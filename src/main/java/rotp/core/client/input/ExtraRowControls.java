package rotp.core.client.input;

import java.util.List;
import java.util.OptionalInt;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.api.skillbar.SkillBarExtraRows;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.client.ClientTickHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.Hotbar;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.ui.AbilitySelectionWheel;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.powersystem.PowerClass;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * The client's side of an add-on's skill bar row ({@link SkillBarExtraRows}): which slot is selected, whether the use key
 * acts on it, and the presses, number keys and scroll that reach it ({@link ExtraRowRules}). The row shares the ability
 * bar's use and switch keys with the "primary" bar of the HUD in use, the one on those keys; with none it is alone on them.
 */
public final class ExtraRowControls {
	public enum Press { PASS, KEEP_VANILLA, CANCEL }

	private static boolean picked;
	private static int slot;
	@Nullable private static ClientKey selectingKey;
	@Nullable private static SkillBarExtraRows.Active row;

	private ExtraRowControls() {}

	/** The row shown now, asked of the providers again. */
	@Nullable
	public static SkillBarExtraRows.Active row() {
		Player player = Minecraft.getInstance().player;
		SkillBarExtraRows.Active active = player == null || player.isSpectator() || ZeroingSpectatorAccess.isRestricted(player)
				? null : SkillBarExtraRows.resolve(player);
		if (active == null) {
			clear();
		}
		else if (row == null || row.row() != active.row()) {
			slot = ExtraRowRules.followSlot(row != null ? names(row) : List.of(), slot, names(active));
		}
		row = active;
		return active;
	}

	private static List<Component> names(SkillBarExtraRows.Active active) {
		return active.row().slots().stream().map(SkillBarExtraRow.Slot::name).toList();
	}

	/**
	 * Whether the row's slots are the next ones of this bar: the row asks for that ({@link SkillBarExtraRow#joined}), and the bar
	 * is the Stand's on the use key they share.
	 */
	public static boolean joins(InputHandler input, @Nullable Hotbar bar) {
		SkillBarExtraRows.Active active = rowBeside(input, bar);
		if (active == null || !active.row().joined()) {
			return false;
		}
		ClientControlScheme scheme = input.getActiveControlScheme();
		return scheme != null && scheme.powerClassCosmetic == PowerClass.STAND;
	}

	public static int selectedSlot() {
		return slot;
	}

	/** The bar of the HUD in use on the ability bar's use key, with something to select; null leaves the row alone. */
	@Nullable
	public static Hotbar primaryHotbar(InputHandler input) {
		if (input == null || input.vanillaKeybinds == null) {
			return null;
		}
		ClientControlScheme scheme = input.getActiveControlScheme();
		if (scheme == null) {
			return null;
		}
		for (Hotbar hotbar : scheme.getCurGroup().hotbars) {
			if (hotbar.useAbilityKey != null && hotbar.useAbilityKey.usesVanillaMapping(input.vanillaKeybinds.useAbility)
					&& hotbar.hasSelectableSlot()) {
				return hotbar;
			}
		}
		return null;
	}

	/** Whether the use key acts on the row now (the row must be shown). */
	public static boolean isFocused(@Nullable Hotbar primary) {
		return row != null && ExtraRowRules.focused(picked, primary != null);
	}

	/** Whether the bar takes the number keys for the row now: with its primary bar, or alone while the switch key is held. */
	public static boolean isSelecting(InputHandler input, @Nullable Hotbar primary) {
		if (row == null || InputHandler.inputsDisabled) {
			return false;
		}
		if (primary != null) {
			return input.isSelectingAbility(primary);
		}
		// a switch key left unbound keeps the bar selecting, as for the HUD's own bars (Hotbar#alwaysSwitchAbility)
		return selectingKey != null || input.vanillaKeybinds != null && input.vanillaKeybinds.switchSpecial.isUnbound();
	}

	/** The row alone takes the number keys: the tenth key's context reads it. */
	static boolean isSelectingAlone(InputHandler input) {
		return row != null && primaryHotbar(input) == null && isSelecting(input, null);
	}

	/** The number keys the player's own bar's selectable slots take before the row's. */
	public static int powerSelectable(@Nullable Hotbar primary) {
		if (primary == null) {
			return 0;
		}
		int count = 0;
		for (boolean selectable : primary.selectableSlots()) {
			if (selectable) count++;
		}
		return count;
	}

	/** A key pressed, before the HUD's own keys see it. */
	static Press onPress(InputHandler input, ClientKey key, KeyModifier modifier) {
		if (InputHandler.inputsDisabled || input.vanillaKeybinds == null) {
			return Press.PASS;
		}
		SkillBarExtraRows.Active active = row();
		if (active == null) {
			return Press.PASS;
		}
		Hotbar primary = primaryHotbar(input);
		if (isSelecting(input, primary)) {
			int numberKey = input.hotbarNumberKey(key);
			if (numberKey >= 0) {
				int extraSlot = ExtraRowRules.slotOfNumberKey(numberKey, powerSelectable(primary), active.row().slots().size());
				if (extraSlot >= 0) {
					pick(extraSlot);
					// the number key's pick stands: the wheel closes without taking the slot under the mouse
					if (Minecraft.getInstance().screen instanceof AbilitySelectionWheel wheel) {
						wheel.closeKeepingSelection();
					}
					return Press.CANCEL;
				}
				// the player's own bar takes its keys; alone, a number key past the row still selects nothing else
				return primary != null ? Press.PASS : Press.CANCEL;
			}
		}
		if (new ClientInputBind(input.vanillaKeybinds.useAbility).keyMatches(key, modifier)) {
			if (!ExtraRowRules.takesUseKey(isFocused(primary), InputHandler.isMouseButton(key), input.standTakesMouseButtons())) {
				return Press.PASS;
			}
			if (SkillBarExtraRows.press(active, slot)) {
				input.onResolvedKeyAsClick(key);
				return Press.CANCEL;
			}
			return Press.KEEP_VANILLA;
		}
		if (primary == null && new ClientInputBind(input.vanillaKeybinds.switchSpecial).keyMatches(key, modifier)) {
			if (selectingKey == null) {
				input.hotbarsSelectionTimestamp = ClientTickHandler.tickCount + ClientUtil.partialTick();
			}
			selectingKey = key;
			return Press.CANCEL;
		}
		return Press.PASS;
	}

	/** A key let go: the row's own selection ends with its switch key, and uses the slot with "release to use". */
	static void onRelease(ClientKey key) {
		if (selectingKey == null || !selectingKey.equals(key)) {
			return;
		}
		selectingKey = null;
		if (row != null && ClientModSettings.getSettingsReadOnly().releaseToUseAbility && !InputHandler.inputsDisabled) {
			SkillBarExtraRows.press(row, slot);
		}
	}

	/**
	 * A scroll step while the bar selects: through the player's own bar and on into the row, round. With the selection wheel
	 * open on that bar the wheel shows the row too (H1-D19), and its pointer follows the step.
	 */
	static boolean onScroll(InputHandler input, double scrollDelta, @Nullable AbilitySelectionWheel wheel) {
		SkillBarExtraRows.Active active = row();
		if (active == null) {
			return false;
		}
		Hotbar primary = primaryHotbar(input);
		if (!ExtraRowRules.scrollReachesRow(wheel != null, wheel != null && primary != null && wheel.abilities == primary)
				|| !isSelecting(input, primary)) {
			return false;
		}
		boolean[] power = primary != null ? primary.selectableSlots() : new boolean[0];
		int position = ExtraRowRules.position(isFocused(primary), primary != null ? primary.slotIndex : 0, slot, power.length);
		int next = ExtraRowRules.cycle(position, power, active.row().slots().size(), scrollDelta > 0);
		if (next >= power.length) {
			pick(next - power.length);
			if (wheel != null) {
				wheel.pointAtExtraSlot(next - power.length);
			}
		}
		else if (next >= 0) {
			primary.pickSlot(next);
			if (wheel != null) {
				wheel.setIgnoreMouseUntilMove(OptionalInt.of(next));
			}
		}
		return true;
	}

	/** The row the wheel open on this bar shows, null for none: the row sits beside the bar on the use key only. */
	@Nullable
	public static SkillBarExtraRows.Active rowBeside(InputHandler input, @Nullable Hotbar wheelBar) {
		SkillBarExtraRows.Active active = row();
		return active != null && wheelBar != null && wheelBar == primaryHotbar(input) ? active : null;
	}

	/** The wheel's pick of a slot of the row (the pointer on it, a click, the switch key let go over it). */
	public static void pickFromWheel(int extraSlot) {
		if (row != null && extraSlot >= 0 && extraSlot < row.row().slots().size()) {
			pick(extraSlot);
		}
	}

	/** The player picked a slot of a bar of the HUD (number key, scroll, wheel, a select key): the use key goes back to it. */
	public static void onPowerSlotPicked(Hotbar hotbar) {
		if (picked && hotbar == primaryHotbar(InputHandler.getInstance())) {
			picked = false;
		}
	}

	private static void pick(int extraSlot) {
		picked = true;
		slot = extraSlot;
	}

	static void clear() {
		picked = false;
		slot = 0;
		selectingKey = null;
		row = null;
	}
}
