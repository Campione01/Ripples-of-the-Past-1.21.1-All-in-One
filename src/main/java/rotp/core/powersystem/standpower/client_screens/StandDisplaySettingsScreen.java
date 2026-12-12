package rotp.core.powersystem.standpower.client_screens;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.PaperConfirmScreen;
import rotp.core.client.ui.utils.ResetConfirmation;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class StandDisplaySettingsScreen extends Screen implements IJojoMenuScreen {
	private static final ResourceLocation WINDOW = JojoMod.resLoc("textures/gui/paper_style/empty3.png");
	private static final int ROW_STEP = 20;
	private static final int CAPTION_HEIGHT = 11;

	private final TabCategory category;
	private final Tab tab;
	private final HoverTip hoverTip = HoverTip.onPaper();
	private final List<Caption> captions = new ArrayList<>();
	private final List<Hover> hovers = new ArrayList<>();
	private PaperKit.Action classicObstructionButton;
	private PaperKit.Action outlineButton;
	private PaperKit.Action compactHotbarButton;
	private PaperKit.Action attackTargetLockButton;
	private PaperKit.Action aimAssistButton;
	private PaperKit.Action auraEnabledButton;
	private PaperKit.Action auraModeButton;
	private static final int AURA_PARAMETERS_PER_PAGE = 5;
	private boolean auraPage;
	private int auraParameterPage;
	/** The aura pager's page number and where it is drawn, null off the aura page. */
	private Component pageText;
	private int pageTextX;
	private int pageTextY;

	private record Caption(Component text, int y) {}

	private record Hover(AbstractWidget widget, Supplier<List<Component>> lines) {}

	public StandDisplaySettingsScreen(TabCategory category, Tab tab) {
		super(Component.translatable("jojo_ripples.menu.stand.display_settings"));
		this.category = category;
		this.tab = tab;
	}

	@Override
	protected void init() {
		captions.clear();
		hovers.clear();
		pageText = null;
		if (auraPage) {
			initAuraPage();
			return;
		}
		int x = getWindowX(this) + 20;
		int controlWidth = getWindowWidth() - 40;
		int height = PaperKit.CONTROL_HEIGHT;
		// two groups: how Stands look, then the skill bar and the paired barrage lock and aim assist
		int y = getWindowY(this) + 30;
		captions.add(new Caption(Component.translatable("jojo_ripples.stand_display.group.look"), y));
		y += CAPTION_HEIGHT;
		classicObstructionButton = addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height, classicObstructionMessage(),
				this::toggleClassicObstruction));
		y += ROW_STEP;
		outlineButton = addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height, outlineMessage(), this::toggleOutline));
		y += ROW_STEP;
		addRenderableWidget(new TransparencySlider(x, y, controlWidth, "jojo_ripples.stand_display.own_transparency", true));
		y += ROW_STEP;
		addRenderableWidget(new TransparencySlider(x, y, controlWidth, "jojo_ripples.stand_display.other_transparency", false));
		y += ROW_STEP;
		addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height,
				Component.translatable("jojo_ripples.stand_display.aura_settings"), () -> openAuraPage(0)));
		y += ROW_STEP + 4;
		captions.add(new Caption(Component.translatable("jojo_ripples.stand_display.group.controls"), y));
		y += CAPTION_HEIGHT;
		compactHotbarButton = addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height, compactHotbarMessage(), () -> {
			ClientModSettings.edit(settings -> settings.compactStandHotbar = !settings.compactStandHotbar, false);
			updateControls();
		}));
		y += ROW_STEP;
		attackTargetLockButton = addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height, attackTargetLockMessage(), () -> {
			ClientModSettings.edit(settings -> settings.broadcasted.standAttackTargetLock =
					!settings.broadcasted.standAttackTargetLock, true);
			updateControls();
		}));
		hovers.add(new Hover(attackTargetLockButton,
				() -> lines(HoverTip.smallTextAndHover("jojo_ripples.stand_display.attack_target_lock"))));
		y += ROW_STEP;
		aimAssistButton = addRenderableWidget(new PaperKit.Action(x, y, controlWidth, height, aimAssistMessage(), () -> {
			ClientModSettings.edit(settings -> settings.broadcasted.standAimAssist =
					!settings.broadcasted.standAimAssist, true);
			updateControls();
		}));
		hovers.add(new Hover(aimAssistButton,
				() -> lines(HoverTip.smallTextAndHover("jojo_ripples.stand_display.aim_assist"))));
		updateControls();
	}

	private static List<Component> lines(Component text) {
		List<Component> lines = new ArrayList<>();
		for (String line : text.getString().split("\n")) {
			lines.add(Component.literal(line));
		}
		return lines;
	}

	private void initAuraPage() {
		int x = getWindowX(this) + 20;
		int y = getWindowY(this) + 30;
		int controlWidth = getWindowWidth() - 40;
		int halfWidth = (controlWidth - 4) / 2;
		int height = PaperKit.CONTROL_HEIGHT;
		StandAuraSettings aura = settings().standAura;

		captions.add(new Caption(Component.translatable("jojo_ripples.stand_display.aura_settings"), y));
		y += CAPTION_HEIGHT;
		auraEnabledButton = addRenderableWidget(new PaperKit.Action(x, y, halfWidth, height, auraEnabledMessage(), () -> {
			ClientModSettings.edit(settings -> settings.standAura.enabled = !settings.standAura.enabled, false);
			auraEnabledButton.setMessage(auraEnabledMessage());
		}));
		auraModeButton = addRenderableWidget(new PaperKit.Action(x + halfWidth + 4, y, halfWidth, height, auraModeMessage(), () -> {
			ClientModSettings.edit(settings -> settings.standAura.mode =
					settings.standAura.mode == StandAuraSettings.Mode.AUTO
							? StandAuraSettings.Mode.OPEN
							: StandAuraSettings.Mode.AUTO, false);
			auraModeButton.setMessage(auraModeMessage());
		}));

		int firstParameter = auraParameterPage * AURA_PARAMETERS_PER_PAGE;
		int lastParameter = Math.min(firstParameter + AURA_PARAMETERS_PER_PAGE, StandAuraSettings.PARAMETERS.size());
		for (int index = firstParameter; index < lastParameter; index++) {
			StandAuraSettings.Parameter parameter = StandAuraSettings.PARAMETERS.get(index);
			addRenderableWidget(new AuraParameterSlider(x, y + 26 + (index - firstParameter) * ROW_STEP, controlWidth,
					parameter, aura));
		}

		int navigationY = getWindowY(this) + getWindowHeight() - 20 - height;
		Component displayLabel = Component.translatable("jojo_ripples.stand_display.display");
		Component resetLabel = Component.translatable("jojo_ripples.stand_display.aura_reset");
		int[] widths = navigationWidths(font.width(displayLabel), font.width(resetLabel), controlWidth);
		addRenderableWidget(new PaperKit.Action(x, navigationY, widths[0], height, displayLabel, () -> {
			auraPage = false;
			rebuildWidgets();
		}));
		int pagerX = x + widths[0] + (controlWidth - widths[0] - widths[1] - PAGER_WIDTH) / 2;
		PaperKit.Action previous = addRenderableWidget(new PaperKit.Action(pagerX, navigationY, ARROW_WIDTH, height,
				Component.literal("<"), () -> openAuraPage(auraParameterPage - 1)));
		previous.active = auraParameterPage > 0;
		pageText = Component.literal((auraParameterPage + 1) + "/" + auraPageCount());
		pageTextX = pagerX + (PAGER_WIDTH - font.width(pageText)) / 2;
		pageTextY = navigationY + (height - 8) / 2;
		PaperKit.Action next = addRenderableWidget(new PaperKit.Action(pagerX + PAGER_WIDTH - ARROW_WIDTH, navigationY,
				ARROW_WIDTH, height, Component.literal(">"), () -> openAuraPage(auraParameterPage + 1)));
		next.active = auraParameterPage + 1 < auraPageCount();
		addRenderableWidget(new PaperKit.Action(x + controlWidth - widths[1], navigationY, widths[1], height, resetLabel,
				() -> ResetConfirmation.ask(
						answer -> minecraft.setScreen(new PaperConfirmScreen(this,
								Component.translatable("jojo_ripples.stand_display.aura_reset.title"),
								Component.translatable("jojo_ripples.stand_display.aura_reset.confirm"),
								Component.translatable("jojo_ripples.config.screen.confirm_reset"), answer)),
						() -> {
							ClientModSettings.edit(settings -> settings.standAura.resetParameters(), false);
							rebuildWidgets();
						})));
	}

	private static final int ARROW_WIDTH = 18;
	private static final int PAGER_WIDTH = 70;

	/**
	 * The Display and Reset buttons' widths for their translated labels, with the pager between them: each gets its text
	 * and a margin of 6 on each side, both shrink alike when that does not fit, and the text then scrolls in its button.
	 */
	static int[] navigationWidths(int displayText, int resetText, int rowWidth) {
		int display = displayText + 12;
		int reset = resetText + 12;
		int room = rowWidth - PAGER_WIDTH - 8;
		if (display + reset > room) {
			int half = room / 2;
			if (display <= half) {
				reset = room - display;
			}
			else if (reset <= half) {
				display = room - reset;
			}
			else {
				display = half;
				reset = room - half;
			}
		}
		return new int[] { display, reset };
	}

	private void openAuraPage(int page) {
		auraPage = true;
		auraParameterPage = Mth.clamp(page, 0, auraPageCount() - 1);
		rebuildWidgets();
	}

	private Component auraEnabledMessage() {
		return Component.translatable("jojo_ripples.stand_display.aura_enabled",
				Component.translatable(settings().standAura.enabled ? "options.on" : "options.off"));
	}

	private Component auraModeMessage() {
		return Component.translatable("jojo_ripples.stand_display.aura_mode",
				Component.translatable("jojo_ripples.stand_display.aura_mode."
						+ settings().standAura.mode.name().toLowerCase(Locale.ROOT)));
	}

	private static int auraPageCount() {
		return (StandAuraSettings.PARAMETERS.size() + AURA_PARAMETERS_PER_PAGE - 1) / AURA_PARAMETERS_PER_PAGE;
	}

	private void toggleClassicObstruction() {
		ClientModSettings.edit(settings -> settings.classicStandObstruction = !settings.classicStandObstruction, false);
		updateControls();
	}

	private void toggleOutline() {
		ClientModSettings.edit(settings -> settings.standOutline = !settings.standOutline, false);
		updateControls();
	}

	private void updateControls() {
		classicObstructionButton.setMessage(classicObstructionMessage());
		outlineButton.active = settings().classicStandObstruction;
		outlineButton.setMessage(outlineMessage());
		compactHotbarButton.setMessage(compactHotbarMessage());
		attackTargetLockButton.setMessage(attackTargetLockMessage());
		aimAssistButton.setMessage(aimAssistMessage());
	}

	private Component aimAssistMessage() {
		return Component.translatable("jojo_ripples.stand_display.aim_assist",
				Component.translatable(settings().broadcasted.standAimAssist ? "options.on" : "options.off"));
	}

	private Component classicObstructionMessage() {
		return Component.translatable("jojo_ripples.stand_display.classic_obstruction",
				Component.translatable(settings().classicStandObstruction ? "options.on" : "options.off"));
	}

	private Component outlineMessage() {
		return Component.translatable("jojo_ripples.stand_display.classic_outline",
				Component.translatable(settings().standOutline ? "options.on" : "options.off"));
	}

	private Component compactHotbarMessage() {
		return Component.translatable("jojo_ripples.stand_display.compact_hotbar",
				Component.translatable(settings().compactStandHotbar ? "options.on" : "options.off"));
	}

	private Component attackTargetLockMessage() {
		return Component.translatable("jojo_ripples.stand_display.attack_target_lock",
				Component.translatable(settings().broadcasted.standAttackTargetLock ? "options.on" : "options.off"));
	}

	private static ClientModSettings.Settings settings() {
		return ClientModSettings.getSettingsReadOnly();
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
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		PaperKit.text(guiGraphics, font, title, (width - font.width(title)) / 2, getWindowY(this) + 14, PaperKit.INK);
		int x = getWindowX(this) + 20;
		for (Caption caption : captions) {
			PaperKit.text(guiGraphics, font, caption.text(), x, caption.y() + 1, PaperKit.INK_SOFT);
		}
		if (pageText != null) {
			PaperKit.text(guiGraphics, font, pageText, pageTextX, pageTextY, PaperKit.INK);
		}
		for (Hover hover : hovers) {
			hoverTip.offer(hover.widget(), mouseX, mouseY, hover.lines());
		}
		renderTabs(guiGraphics, this);
		renderTabTooltip(guiGraphics, this, mouseX, mouseY);
		hoverTip.render(guiGraphics, font, mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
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

	/** The settings screen's paper slider: a light track filled to the handle, the value in ink with a paper rim. */
	private abstract static class PaperSlider extends AbstractSliderButton {
		private PaperSlider(int x, int y, int width, double value) {
			super(x, y, width, PaperKit.CONTROL_HEIGHT, Component.empty(), value);
		}

		@Override
		public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			int x = getX();
			int y = getY();
			boolean hot = isHoveredOrFocused() && active;
			graphics.fill(x, y, x + width, y + height, hot ? PaperKit.INK_SOFT : PaperKit.LINE);
			graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PaperKit.PAPER_LIGHT);
			int handle = x + 1 + (int) (value * (width - 4));
			graphics.fill(x + 1, y + 1, handle, y + height - 1, active ? PaperKit.ACCENT_FILL : PaperKit.PANEL);
			graphics.fill(handle, y + 1, handle + 2, y + height - 1, active ? PaperKit.ACCENT : PaperKit.LINE);
			if (isFocused()) {
				graphics.renderOutline(x - 1, y - 1, width + 2, height + 2, PaperKit.INK);
			}
			var font = Minecraft.getInstance().font;
			String text = PaperKit.oneLine(font, getMessage().getString(), width - 6);
			Component label = Component.literal(text);
			int textX = x + (width - font.width(label)) / 2;
			int textY = y + (height - 8) / 2;
			PaperKit.text(graphics, font, label, textX - 1, textY, PaperKit.PAPER_LIGHT);
			PaperKit.text(graphics, font, label, textX + 1, textY, PaperKit.PAPER_LIGHT);
			PaperKit.text(graphics, font, label, textX, textY - 1, PaperKit.PAPER_LIGHT);
			PaperKit.text(graphics, font, label, textX, textY + 1, PaperKit.PAPER_LIGHT);
			PaperKit.text(graphics, font, label, textX, textY, active ? PaperKit.INK : PaperKit.INK_SOFT);
		}
	}

	private static class TransparencySlider extends PaperSlider {
		private final String translationKey;
		private final boolean ownStand;

		private TransparencySlider(int x, int y, int width, String translationKey, boolean ownStand) {
			super(x, y, width, initialValue(ownStand));
			this.translationKey = translationKey;
			this.ownStand = ownStand;
			updateMessage();
		}

		private static double initialValue(boolean ownStand) {
			float transparency = ownStand ? settings().standTransparency : settings().standOthersTransparency;
			return Mth.clamp(transparency, 0.0F, 100.0F) / 100.0D;
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable(translationKey, Math.round(value * 100.0D)));
		}

		@Override
		protected void applyValue() {
			float transparency = (float) Math.round(value * 100.0D);
			ClientModSettings.edit(settings -> {
				if (ownStand) {
					settings.standTransparency = transparency;
				}
				else {
					settings.standOthersTransparency = transparency;
				}
			}, false);
		}
	}

	private static class AuraParameterSlider extends PaperSlider {
		private final StandAuraSettings.Parameter parameter;

		private AuraParameterSlider(int x, int y, int width, StandAuraSettings.Parameter parameter, StandAuraSettings settings) {
			super(x, y, width, parameter.normalized(settings));
			this.parameter = parameter;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			float current = parameter.fromNormalized(value);
			setMessage(Component.translatable("options.generic_value",
					Component.translatable("jojo_ripples.stand_aura.parameter." + parameter.name()),
					Component.literal(String.format(Locale.ROOT, "%.3f", current))));
		}

		@Override
		protected void applyValue() {
			float current = parameter.fromNormalized(value);
			ClientModSettings.edit(settings -> parameter.set(settings.standAura, current), false);
		}
	}
}
