package rotp.core.powersystem.standpower.client_screens;

import javax.annotation.Nullable;

import rotp.core.client.ui.KeybindsEditingUI;
import rotp.core.client.ui.screen_widgets.ToggleButton;
import rotp.core.client.ui.screen_widgets.ToggleSwitch;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.compat.v1_21_4.GuiScissor;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandToggle;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * One Stand toggle's row in the classic look, as the official 0.4 screen lays it (its ClientStandToggle): the switch, the
 * toggle's icon, its name, its key and the eye that keeps it on the HUD, on this port's toggles and settings.
 */
final class ClassicStandToggleRow implements Renderable {
	static final int ROW_STEP = 24;
	static final int ICON_BOX = 24;
	static final GuiIcon SWITCH_DISABLED = new GuiIcon(JojoMod.resLoc("textures/gui/classic/sprites/hud_switch_disabled.png"), 20, 20);

	final StandToggle toggle;
	final ToggleSwitch toggleSwitch;
	@Nullable
	final Button keybindButton;
	final ToggleButton visibilityToggle;
	private final long openedAt;

	ClassicStandToggleRow(StandToggle toggle, int x, int y, KeybindsEditingUI keybinds, @Nullable KeyMapping key, long openedAt) {
		this.toggle = toggle;
		this.openedAt = openedAt;
		this.keybindButton = key != null ? keybinds.addKeybind(key, x + 155, y, 50, 20).button : null;
		this.toggleSwitch = new ToggleSwitch(x + 4, y + 2, () -> isOn(toggle),
				on -> ClientModSettings.edit(settings -> toggle.flip(settings.broadcasted), true));
		this.visibilityToggle = new ToggleButton(x + 211, y + 5,
				() -> toggle.isAlwaysShown(ClientModSettings.getSettingsReadOnly()),
				shown -> ClientModSettings.edit(settings -> toggle.setAlwaysShown(settings, shown), false));
	}

	static boolean isOn(StandToggle toggle) {
		return toggle.isOn(ClientModSettings.getSettingsReadOnly().broadcasted);
	}

	/** The official text of the toggle's name, without its state: the switch shows that. */
	static String nameKey(StandToggle toggle) {
		return switch (toggle) {
			case BREAK_BLOCKS -> "jojo_ripples.stand_toggles.destroy_blocks";
			case PICK_UP_ITEMS -> "jojo_ripples.stand_toggles.stand_pick_up_items";
			case BEYOND_EFFECTIVE_RANGE -> "jojo_ripples.stand_toggles.stand_move_beyond_eff_range";
		};
	}

	/** The official settings icon of the toggle, and the one it shows while off, if it has its own. */
	static String iconName(StandToggle toggle, boolean on) {
		return switch (toggle) {
			case BREAK_BLOCKS -> "stands_break_blocks";
			case PICK_UP_ITEMS -> "stand_pick_up_items";
			case BEYOND_EFFECTIVE_RANGE -> on ? "stand_range_max" : "stand_range_effective";
		};
	}

	private static GuiIcon icon(String name) {
		return new GuiIcon(JojoMod.resLoc("textures/gui/classic/sprites/settings/" + name + ".png"), 16, 16);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		boolean on = isOn(toggle);
		toggleSwitch.setTooltip(Tooltip.create(CommonComponents.optionStatus(on).copy().withStyle(ChatFormatting.BLACK)));
		visibilityToggle.setTooltip(Tooltip.create(CommonComponents.optionStatus(
				Component.translatable("jojo_ripples.toggle.show_in_hud"), visibilityToggle.getState())
				.copy().withStyle(ChatFormatting.BLACK)));

		toggleSwitch.render(guiGraphics, mouseX, mouseY, partialTick);

		int x = toggleSwitch.getX();
		int y = toggleSwitch.getY();
		RenderSystem.enableBlend();
		renderIcon(guiGraphics, x + 28, y - 4, on);
		Font font = Minecraft.getInstance().font;
		renderScrollingString(guiGraphics, font, Component.translatable(nameKey(toggle)), x + 52, y, x + 150, y + 16,
				0xFF000000, openedAt);
		if (keybindButton != null) {
			keybindButton.render(guiGraphics, mouseX, mouseY, partialTick);
		}
		visibilityToggle.render(guiGraphics, mouseX, mouseY, partialTick);

		if (toggleSwitch.isHovered() || visibilityToggle.isHovered()) {
			TooltipParams.set(TooltipParams.paperStyle());
		}
	}

	private void renderIcon(GuiGraphics guiGraphics, int x, int y, boolean on) {
		boolean ownOffIcon = toggle == StandToggle.BEYOND_EFFECTIVE_RANGE;
		if (on || !ownOffIcon) {
			renderCentred(icon(iconName(toggle, true)), guiGraphics, x, y);
		}
		if (!on) {
			renderCentred(ownOffIcon ? icon(iconName(toggle, false)) : SWITCH_DISABLED, guiGraphics, x, y);
		}
	}

	private static void renderCentred(GuiIcon icon, GuiGraphics guiGraphics, int x, int y) {
		int offset = (int) (ICON_BOX - icon.width) / 2;
		icon.render(guiGraphics.pose(), x + offset, y + offset);
	}

	/** The official left-aligned scrolling line without shadow (its ScrollingStringButton): a long name slides to and fro. */
	static void renderScrollingString(GuiGraphics guiGraphics, Font font, Component text, int minX, int minY, int maxX, int maxY,
			int color, long startingTime) {
		int textWidth = font.width(text);
		int y = (minY + maxY - 9) / 2 + 1;
		int maxWidth = maxX - minX;
		if (textWidth > maxWidth) {
			int overflow = textWidth - maxWidth;
			double seconds = (Util.getMillis() - startingTime) / 1000.0;
			double period = Math.max(overflow * 0.5, 3.0);
			double phase = 1 - (Math.sin((Math.PI / 2) * Math.cos((Math.PI * 2) * seconds / period)) / 2.0 + 0.5);
			double shift = Mth.lerp(phase, 0.0, overflow);
			GuiScissor.enableScissor(guiGraphics, minX, minY, maxX, maxY);
			guiGraphics.drawString(font, text, minX - (int) shift, y, color, false);
			guiGraphics.disableScissor();
		}
		else {
			guiGraphics.drawString(font, text, minX, y, color, false);
		}
	}
}
