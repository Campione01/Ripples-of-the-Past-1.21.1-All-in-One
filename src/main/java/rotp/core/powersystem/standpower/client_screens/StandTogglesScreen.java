package rotp.core.powersystem.standpower.client_screens;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.client.input.InputHandler;
import rotp.core.client.ui.ClassicLook;
import rotp.core.client.ui.KeybindsEditingUI;
import rotp.core.client.ui.hud_power.StandTogglesHud;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandToggle;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;

import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The Stand toggles: per toggle its switch, whether its icon stays on the HUD (the Client HUD settings' row of the same
 * setting) and the key that flips it, which opens Key Binds. The keys start unbound. The classic look shows the official
 * 0.4 rows instead (ClassicStandToggleRow), their keys bound in place.
 */
public class StandTogglesScreen extends Screen implements IJojoMenuScreen {
	private static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/paper_style/empty3.png");
	static final int ROW_STEP = 46;
	private static final int KEY_BUTTON_WIDTH = 96;

	private final TabCategory category;
	private final Tab tab;
	private final Map<StandToggle, PaperKit.Action> buttons = new EnumMap<>(StandToggle.class);
	private final List<Runnable> hoverOffers = new ArrayList<>();
	private final HoverTip hoverTip = HoverTip.onPaper();
	private boolean classic;
	private KeybindsEditingUI keybinds;
	private int mouseX;
	private int mouseY;

	public StandTogglesScreen(TabCategory category, Tab tab) {
		super(Component.translatable("jojo_ripples.menu.stand.toggles"));
		this.category = category;
		this.tab = tab;
	}

	@Override
	protected void init() {
		buttons.clear();
		hoverOffers.clear();
		classic = ClassicLook.on();
		if (classic) {
			initClassic();
			return;
		}
		int x = iconX() + StandToggle.ICON_SIZE + 4;
		int width = getWindowWidth() - 40 - StandToggle.ICON_SIZE - 4;
		for (StandToggle toggle : StandToggle.values()) {
			int y = rowY(toggle);
			PaperKit.Action button = addRenderableWidget(new PaperKit.Action(x, y, width, PaperKit.CONTROL_HEIGHT, message(toggle), () -> {
				ClientModSettings.edit(settings -> toggle.flip(settings.broadcasted), true);
				buttons.get(toggle).setMessage(message(toggle));
			}));
			buttons.put(toggle, button);
			hoverOffers.add(() -> hoverTip.offer(button, mouseX, mouseY, () -> lines(HoverTip.smallTextAndHover(toggle.langKey()))));

			int lineY = y + PaperKit.CONTROL_HEIGHT + 4;
			PinBox pin = addRenderableWidget(new PinBox(x, lineY, width - KEY_BUTTON_WIDTH - 4, toggle));
			hoverOffers.add(() -> hoverTip.offer(pin, mouseX, mouseY,
					() -> List.of(Component.translatable("jojo_ripples.stand_toggles.pin_hint"))));
			addRenderableWidget(new PaperKit.Action(x + width - KEY_BUTTON_WIDTH, lineY, KEY_BUTTON_WIDTH,
					PaperKit.CONTROL_HEIGHT, keyMessage(toggle), () -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))));
		}
	}

	// the official 0.4 screen: a row per toggle from the window's top, 24 apart, with its key bound where it is
	private void initClassic() {
		keybinds = new KeybindsEditingUI();
		long openedAt = Util.getMillis();
		int x = getWindowX(this);
		int y = getWindowY(this) + 8;
		for (StandToggle toggle : StandToggle.values()) {
			ClassicStandToggleRow row = new ClassicStandToggleRow(toggle, x, y, keybinds, keyOf(toggle), openedAt);
			addWidget(row.toggleSwitch);
			if (row.keybindButton != null) {
				addWidget(row.keybindButton);
			}
			addWidget(row.visibilityToggle);
			addRenderableOnly(row);
			y += ClassicStandToggleRow.ROW_STEP;
		}
		keybinds.refresh();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return classic && keybinds.keyPressed(keyCode, scanCode, modifiers) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
		return classic && keybinds.keyReleased(keyCode, scanCode, modifiers) || super.keyReleased(keyCode, scanCode, modifiers);
	}

	private static List<Component> lines(Component text) {
		List<Component> lines = new ArrayList<>();
		for (String line : text.getString().split("\n")) {
			lines.add(Component.literal(line));
		}
		return lines;
	}

	private int iconX() {
		return getWindowX(this) + 20;
	}

	private int rowY(StandToggle toggle) {
		return getWindowY(this) + 32 + toggle.ordinal() * ROW_STEP;
	}

	private static boolean isOn(StandToggle toggle) {
		return toggle.isOn(ClientModSettings.getSettingsReadOnly().broadcasted);
	}

	private static Component message(StandToggle toggle) {
		return Component.translatable(toggle.langKey(), Component.translatable(isOn(toggle) ? "options.on" : "options.off"));
	}

	/** The toggle's own key as Key Binds names it; "Not Bound" until the player gives one. */
	static Component keyMessage(StandToggle toggle) {
		KeyMapping mapping = keyOf(toggle);
		Component name = mapping != null ? mapping.getTranslatedKeyMessage() : Component.translatable("key.keyboard.unknown");
		return Component.translatable("jojo_ripples.stand_toggles.key", name);
	}

	@Nullable
	private static KeyMapping keyOf(StandToggle toggle) {
		InputHandler input = InputHandler.getInstance();
		return input != null && input.vanillaKeybinds != null ? input.vanillaKeybinds.standToggleKeys.get(toggle) : null;
	}

	@Override
	public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		// the menu blur takes in all that is drawn before it: the window goes on top of it, under the controls
		super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
		BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), WINDOW,
				getWindowX(this), getWindowY(this), getWindowWidth(), getWindowHeight(), 0,
				0, 0, getWindowWidth(), getWindowHeight(), 256, 256, BlitFloat.NO_TINT);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		if (classic) {
			renderTabs(guiGraphics, this);
			renderTabTooltip(guiGraphics, this, mouseX, mouseY);
			return;
		}
		PaperKit.text(guiGraphics, font, title, (width - font.width(title)) / 2, getWindowY(this) + 14, PaperKit.INK);
		for (StandToggle toggle : StandToggle.values()) {
			int size = StandToggle.ICON_SIZE;
			BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), StandTogglesHud.TEXTURE,
					iconX(), rowY(toggle) + 1, size, size, 0,
					toggle.iconU(), toggle.iconV(isOn(toggle)), size, size, StandToggle.values().length * size, 2 * size,
					BlitFloat.NO_TINT);
		}
		hoverOffers.forEach(Runnable::run);
		renderTabs(guiGraphics, this);
		renderTabTooltip(guiGraphics, this, mouseX, mouseY);
		hoverTip.render(guiGraphics, font, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
		if (classic && keybinds.mouseClicked(button)) {
			return true;
		}
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public TabCategory getTabCategory() {
		return category;
	}

	@Override
	public Tab getTab() {
		return tab;
	}

	/** The paper tick box that keeps a toggle's icon on the HUD, with its label beside it. */
	private static final class PinBox extends AbstractWidget {
		private final StandToggle toggle;

		private PinBox(int x, int y, int width, StandToggle toggle) {
			super(x, y, width, PaperKit.CONTROL_HEIGHT, Component.translatable("jojo_ripples.stand_toggles.pin"));
			this.toggle = toggle;
		}

		private boolean pinned() {
			return toggle.isAlwaysShown(ClientModSettings.getSettingsReadOnly());
		}

		@Override
		public void onClick(double mouseX, double mouseY) {
			boolean pinned = !pinned();
			ClientModSettings.edit(settings -> toggle.setAlwaysShown(settings, pinned), false);
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			var font = Minecraft.getInstance().font;
			int boxY = getY() + (height - PaperKit.TICK_BOX) / 2;
			PaperKit.tickBox(graphics, getX(), boxY, pinned(), active, isHoveredOrFocused());
			String label = PaperKit.oneLine(font, getMessage().getString(), width - PaperKit.TICK_BOX - 4);
			PaperKit.text(graphics, font, Component.literal(label), getX() + PaperKit.TICK_BOX + 4, getY() + (height - 8) / 2,
					PaperKit.INK);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
