package rotp.core.client.ui;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * The official 0.4 key buttons that bind a key where they are (its KeybindsEditingUI, after vanilla's KeyBindsScreen):
 * a click selects the key, the next key released, with a modifier held, becomes it, and Escape unbinds it. The key is
 * saved with the game's options, as Key Binds saves it.
 */
public class KeybindsEditingUI {
	@Nullable
	public KeyMapping selectedKey;
	public final List<KeybindEntry> entries = new ArrayList<>();
	public long lastKeySelection;
	private InputConstants.Key lastPressedKey = InputConstants.UNKNOWN;
	private InputConstants.Key lastPressedModifier = InputConstants.UNKNOWN;
	private boolean isLastKeyHeldDown = false;
	private boolean isLastModifierHeldDown = false;

	public KeybindEntry addKeybind(KeyMapping keybind, int x, int y, int width, int height) {
		KeybindEntry entry = new KeybindEntry(this, keybind, x, y, width, height);
		entries.add(entry);
		return entry;
	}

	public void refresh() {
		KeyMapping.resetMapping();
		entries.forEach(KeybindEntry::refreshEntry);
	}

	public static class KeybindEntry {
		public final KeybindsEditingUI parent;
		public final Button button;
		public final KeyMapping keybind;

		public KeybindEntry(KeybindsEditingUI parent, KeyMapping keybind, int x, int y, int width, int height) {
			this.parent = parent;
			this.keybind = keybind;
			this.button = Button.builder(CommonComponents.EMPTY, b -> parent.select(keybind)).bounds(x, y, width, height).build();
		}

		public void refreshEntry() {
			button.setMessage(keybind.getTranslatedKeyMessage());
			button.setTooltip(null);
			if (parent.selectedKey == keybind) {
				button.setMessage(Component.literal("> ")
						.append(button.getMessage().copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
						.append(" <")
						.withStyle(ChatFormatting.YELLOW));
			}
		}
	}

	/** A key's button was pressed: it takes the keys pressed from now on, not one pressed for another key. */
	public void select(KeyMapping keybind) {
		selectedKey = keybind;
		lastPressedKey = InputConstants.UNKNOWN;
		lastPressedModifier = InputConstants.UNKNOWN;
		isLastKeyHeldDown = false;
		isLastModifierHeldDown = false;
		refresh();
	}

	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (selectedKey == null) {
			return false;
		}
		InputConstants.Key key = InputConstants.getKey(keyCode, scanCode);
		if (lastPressedModifier == InputConstants.UNKNOWN && KeyModifier.isKeyCodeModifier(key)) {
			lastPressedModifier = key;
			isLastModifierHeldDown = true;
		}
		else {
			lastPressedKey = key;
			isLastKeyHeldDown = true;
		}
		return true;
	}

	public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
		if (selectedKey == null || Minecraft.ON_OSX && scanCode == 63) {
			return false;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			selectedKey.setKeyModifierAndCode(KeyModifier.NONE, InputConstants.UNKNOWN);
			save(selectedKey, InputConstants.UNKNOWN);
			lastPressedKey = InputConstants.UNKNOWN;
			lastPressedModifier = InputConstants.UNKNOWN;
			isLastKeyHeldDown = false;
			isLastModifierHeldDown = false;
		}
		else {
			InputConstants.Key key = InputConstants.getKey(keyCode, scanCode);
			if (lastPressedKey.equals(key)) {
				isLastKeyHeldDown = false;
			}
			else if (lastPressedModifier.equals(key)) {
				isLastModifierHeldDown = false;
			}
			else {
				// held before the key was selected (the Enter or Space that pressed its button): it binds nothing
				return true;
			}
			if (isLastKeyHeldDown || isLastModifierHeldDown) {
				return true;
			}
			if (!lastPressedKey.equals(InputConstants.UNKNOWN)) {
				selectedKey.setKeyModifierAndCode(KeyModifier.getKeyModifier(lastPressedModifier), lastPressedKey);
				save(selectedKey, lastPressedKey);
			}
			else {
				selectedKey.setKeyModifierAndCode(KeyModifier.NONE, lastPressedModifier);
				save(selectedKey, lastPressedModifier);
			}
			lastPressedKey = InputConstants.UNKNOWN;
			lastPressedModifier = InputConstants.UNKNOWN;
		}
		selectedKey = null;
		lastKeySelection = Util.getMillis();
		refresh();
		return true;
	}

	/** A mouse button pressed while a key is selected becomes it, as on vanilla's Key Binds screen. */
	public boolean mouseClicked(int button) {
		if (selectedKey == null) {
			return false;
		}
		setKey(selectedKey, InputConstants.Type.MOUSE.getOrCreate(button));
		lastPressedKey = InputConstants.UNKNOWN;
		lastPressedModifier = InputConstants.UNKNOWN;
		isLastKeyHeldDown = false;
		isLastModifierHeldDown = false;
		selectedKey = null;
		lastKeySelection = Util.getMillis();
		refresh();
		return true;
	}

	/** Saves the key with the game's options. */
	void save(KeyMapping keyBinding, InputConstants.Key input) {
		setKey(keyBinding, input);
	}

	private static void setKey(KeyMapping keyBinding, InputConstants.Key input) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.options.setKey(keyBinding, input);
	}
}
