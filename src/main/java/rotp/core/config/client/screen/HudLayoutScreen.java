package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudLayoutText;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuTab;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.ClientModSettings.HudPlacement;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.config.client.screen.PaperUi.Glyph;
import rotp.core.config.editor.ConfigEntry;

/**
 * The HUD layout page of the JoJo menu's settings: every HUD element by module, each with Edit (the layout editor on that
 * element), its reset, and a mark when the player has placed it. Edit all opens the editor on everything at once; Reset
 * all asks first. Editing needs a world, as the editor shows the game's own HUD.
 */
public final class HudLayoutScreen extends Screen implements IJojoMenuScreen {
	private static final String TEXT = "jojo_ripples.hud_layout.";
	private static final int MAX_WIDTH = 480;
	private static final int MAX_HEIGHT = 380;
	private static final int SIDE_TABS = 60;
	private static final int TALL_HEADER_FROM = 190;
	private static final int TOOLBAR = 22;
	private static final int FOOTER = 26;
	private static final int CLEAR_WIDTH = 14;
	private static final int CONFIRM_WIDTH = 260;
	private static final float CONFIRM_Z = 500F;
	// the search stays while the game runs, as the settings pages' do
	private static String search = "";

	@Nullable private final Screen lastScreen;
	private int windowWidth = DEFAULT_WIDTH;
	private int windowHeight = DEFAULT_HEIGHT;
	@Nullable private HudLayoutRows list;
	private double scroll;
	@Nullable private ConfigControls.PaperField searchBox;
	private PaperAction editAll;
	private PaperAction resetAll;
	private PaperAction confirmReset;
	private PaperAction confirmCancel;
	private boolean confirming;
	private boolean focusedOnce;
	@Nullable private List<Component> tooltipNow;
	private final HoverTip hoverTip = HoverTip.onPaper();

	public HudLayoutScreen(@Nullable Screen lastScreen) {
		super(Component.translatable(TEXT + "title"));
		this.lastScreen = lastScreen;
	}

	Font font() {
		return font;
	}

	@Override
	public int getWindowX(Screen screen) {
		return (screen.width - windowWidth) / 2;
	}

	@Override
	public int getWindowY(Screen screen) {
		return (screen.height - windowHeight) / 2;
	}

	@Override
	public int getWindowWidth() {
		return windowWidth;
	}

	@Override
	public int getWindowHeight() {
		return windowHeight;
	}

	@Override
	public List<TabCategory> activeCategories() {
		// the title screen has no player for the power categories to ask
		return minecraft.player != null ? TabCategory.getActiveCategories() : List.of(JojoMenuTabs.CATEGORY_SETTINGS);
	}

	@Override
	public TabCategory getTabCategory() {
		return JojoMenuTabs.CATEGORY_SETTINGS;
	}

	@Override
	public Tab getTab() {
		return JojoMenuTabs.SETTINGS_HUD_LAYOUT;
	}

	/** The editor draws over the game's own HUD, so it needs a world. */
	boolean canEdit() {
		return minecraft != null && minecraft.level != null && minecraft.player != null;
	}

	private int headerHeight() {
		return windowHeight >= TALL_HEADER_FROM ? 33 : 21;
	}

	private int bandHeight() {
		if (canEdit()) {
			return 0;
		}
		return PaperUi.fit(font, Component.translatable(TEXT + "no_world").getString(), windowWidth - 36, 2).size() == 1 ? 15 : 25;
	}

	@Override
	protected void init() {
		windowWidth = Math.max(180, Math.min(MAX_WIDTH, width - SIDE_TABS));
		windowHeight = Math.min(MAX_HEIGHT, height - 8);
		int x = getWindowX(this);
		int y = getWindowY(this);
		if (list != null) {
			scroll = list.getScrollAmount();
		}

		int toolbarY = y + headerHeight() + bandHeight();
		Component editAllText = Component.translatable(TEXT + "edit_all");
		int editAllWidth = Math.max(56, font.width(editAllText) + 16);
		int fieldWidth = windowWidth - 18 - CLEAR_WIDTH - 3 - 4 - editAllWidth;
		ConfigControls.PaperField field = new ConfigControls.PaperField(font, Component.translatable(TEXT + "search"), ConfigEntry.Kind.STRING);
		field.setHint(Component.translatable(TEXT + "search.hint"));
		field.setValue(search);
		field.place(x + 9, toolbarY + 2, fieldWidth, PaperUi.CONTROL_HEIGHT);
		field.setResponder(text -> {
			if (!text.equals(search)) {
				search = text;
				if (list != null) {
					list.setScrollAmount(0);
					list.rebuild(search);
				}
			}
		});
		searchBox = addRenderableWidget(field);
		addClearButton(field, x + 9 + fieldWidth + 3, toolbarY + 2);
		editAll = addRenderableWidget(new PaperAction(x + windowWidth - 9 - editAllWidth, toolbarY + 2, editAllWidth,
				PaperUi.CONTROL_HEIGHT, editAllText, button -> edit(null)));

		int listY = toolbarY + TOOLBAR;
		int listHeight = Math.max(PaperUi.ROW_HEIGHT, y + windowHeight - FOOTER - listY);
		list = addRenderableWidget(new HudLayoutRows(minecraft, this, x + 2, listY, windowWidth - 4, listHeight));
		list.rebuild(search);
		list.setScrollAmount(scroll);

		int buttonY = y + windowHeight - FOOTER + 5;
		int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
		addRenderableWidget(new PaperAction(x + windowWidth - 9 - doneWidth, buttonY, doneWidth, PaperUi.CONTROL_HEIGHT,
				CommonComponents.GUI_DONE, button -> onClose()));
		Component resetText = Component.translatable(TEXT + "reset_all");
		resetAll = addRenderableWidget(new PaperAction(x + 9, buttonY, Math.max(50, font.width(resetText) + 16), PaperUi.CONTROL_HEIGHT,
				resetText, button -> confirming = true));

		// the confirm card's own buttons: drawn and pressed only while it is up, over everything else
		confirmReset = new PaperAction(0, 0, Math.max(60, font.width(resetText) + 16), PaperUi.CONTROL_HEIGHT, resetText, button -> {
			confirming = false;
			ClientModSettings.edit(settings -> settings.hudLayout.elements.clear(), false);
		});
		confirmCancel = new PaperAction(0, 0, Math.max(60, font.width(CommonComponents.GUI_CANCEL) + 16), PaperUi.CONTROL_HEIGHT,
				CommonComponents.GUI_CANCEL, button -> confirming = false);
	}

	/** The small button at the search field's end that empties it; only an outline while there is nothing to clear. */
	private void addClearButton(ConfigControls.PaperField field, int x, int y) {
		addRenderableWidget(new PaperAction(x, y, CLEAR_WIDTH, PaperUi.CONTROL_HEIGHT, Component.literal("×"), button -> {
			field.setValue("");
			setFocused(field);
		}) {
			@Override
			public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				active = !field.getValue().isEmpty();
				super.renderWidget(graphics, mouseX, mouseY, partialTick);
			}
		});
	}

	// a rebuild (back from the editor) keeps the player's place rather than focusing the first row
	@Override
	protected void setInitialFocus() {
		if (!focusedOnce) {
			focusedOnce = true;
			super.setInitialFocus();
		}
	}

	/** Opens the editor on one element, or on all of them ({@code id} null). */
	void edit(@Nullable String id) {
		if (!canEdit()) {
			return;
		}
		if (list != null) {
			scroll = list.getScrollAmount();
		}
		minecraft.setScreen(new HudLayoutEditScreen(this, id));
	}

	void resetOne(String id) {
		HudSpec spec = HudLayout.spec(id);
		ClientModSettings.edit(settings -> {
			settings.hudLayout.elements.remove(id);
			if (spec != null) {
				settings.hudLayout.elements.remove(spec.id());
				spec.aliases().forEach(settings.hudLayout.elements::remove);
			}
		}, false);
	}

	void showTooltip(List<Component> lines) {
		tooltipNow = lines;
	}

	/** The hover box of an element's row: its whole name when cut, its help line, and how the player placed it. */
	List<Component> hoverLines(String id, boolean nameCut) {
		HudSpec spec = HudLayout.spec(id);
		if (spec == null) {
			return List.of();
		}
		List<Component> lines = new ArrayList<>();
		if (nameCut) {
			lines.add(HudLayoutText.name(spec));
		}
		Component hint = HudLayoutText.hint(spec);
		if (hint != null) {
			lines.add(hint);
		}
		HudPlacement entry = HudLayout.entry(id);
		if (entry != null) {
			int percent = Math.round(entry.scale * 100);
			lines.add(percent == 100 ? Component.translatable(TEXT + "moved")
					: Component.translatable(TEXT + "moved_scaled", Component.translatable(TEXT + "scale", percent)));
		}
		return lines;
	}

	private boolean anyPlaced() {
		ClientModSettings instance = ClientModSettings.getInstance();
		return instance != null && !ClientModSettings.getSettingsReadOnly().hudLayout.elements.isEmpty();
	}

	@Override
	public void onClose() {
		minecraft.setScreen(lastScreen);
	}

	@Override
	public boolean isPauseScreen() {
		return lastScreen != null;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (confirming) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				confirming = false;
			}
			return true;
		}
		if (list != null && list.pageKey(keyCode, getFocused())) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
		if (confirming) {
			if (!confirmReset.mouseClicked(mouseX, mouseY, button)) {
				confirmCancel.mouseClicked(mouseX, mouseY, button);
			}
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			IJojoMenuTab tab = getTabAt(mouseX, mouseY, this);
			if (tab == JojoMenuTabs.SETTINGS_HUD_LAYOUT || tab == JojoMenuTabs.CATEGORY_SETTINGS) {
				return true;
			}
		}
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		return confirming || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		hoverTip.cancel();
		return confirming || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.blitSprite(PaperUi.WINDOW, getWindowX(this), getWindowY(this), windowWidth, windowHeight);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		// under the confirm card nothing answers the pointer
		int pointerX = confirming ? -1 : mouseX;
		int pointerY = confirming ? -1 : mouseY;
		editAll.active = canEdit();
		resetAll.active = anyPlaced();
		tooltipNow = null;
		super.render(graphics, pointerX, pointerY, partialTick);
		renderHeader(graphics);
		renderBand(graphics);
		renderTabs(graphics, this);
		if (!confirming) {
			renderTooltip();
			renderTabTooltip(graphics, this, mouseX, mouseY);
			offerHoverTips(mouseX, mouseY);
		}
		else {
			renderConfirm(graphics, mouseX, mouseY, partialTick);
		}
		hoverTip.render(graphics, font, pointerX, pointerY);
	}

	private void offerHoverTips(int mouseX, int mouseY) {
		if (searchBox != null) {
			hoverTip.offer(searchBox, mouseX, mouseY, () -> List.of(Component.translatable(TEXT + "search.mod_hint")));
		}
		if (!editAll.active) {
			hoverTip.offer(editAll, mouseX, mouseY, () -> List.of(Component.translatable(TEXT + "no_world")));
		}
		else {
			hoverTip.offer(editAll, mouseX, mouseY, () -> List.of(Component.translatable(TEXT + "edit_all.hint")));
		}
		if (list != null) {
			HudLayoutRows.Row row = list.rowAt(mouseX, mouseY);
			if (row != null) {
				row.offerHoverTip(hoverTip, mouseX, mouseY, list.getY(), list.getBottom());
			}
		}
	}

	private void renderHeader(GuiGraphics graphics) {
		int x = getWindowX(this);
		int y = getWindowY(this);
		Component name = title.copy().withStyle(ChatFormatting.BOLD);
		PaperUi.text(graphics, font, name, x + (windowWidth - font.width(name)) / 2, y + 7, PaperUi.INK);
		if (windowHeight >= TALL_HEADER_FROM) {
			String shown = PaperUi.oneLine(font, Component.translatable(TEXT + "desc").getString(), windowWidth - 24);
			PaperUi.text(graphics, font, Component.literal(shown), x + (windowWidth - font.width(shown)) / 2, y + 18, PaperUi.INK_SOFT);
		}
		int lineY = y + headerHeight() - 2;
		graphics.fill(x + 8, lineY, x + windowWidth - 8, lineY + 1, PaperUi.LINE_SOFT);
		int footerY = y + windowHeight - FOOTER;
		graphics.fill(x + 8, footerY, x + windowWidth - 8, footerY + 1, PaperUi.LINE_SOFT);
	}

	/** With no world, why Edit cannot be pressed. */
	private void renderBand(GuiGraphics graphics) {
		if (canEdit()) {
			return;
		}
		int x = getWindowX(this) + 8;
		int y = getWindowY(this) + headerHeight() - 1;
		List<FormattedCharSequence> lines = PaperUi.fit(font, Component.translatable(TEXT + "no_world").getString(), windowWidth - 36, 2);
		int height = bandHeight() - 1;
		graphics.fill(x, y, x + windowWidth - 16, y + height, PaperUi.PANEL);
		PaperUi.glyph(graphics, Glyph.LOCK, x + 4, y + (height - 9) / 2, PaperUi.INK_SOFT);
		int textY = y + (height - lines.size() * 10 + 2) / 2;
		for (FormattedCharSequence line : lines) {
			PaperUi.text(graphics, font, line, x + 16, textY, PaperUi.INK);
			textY += 10;
		}
	}

	/** A paper card over the dimmed page: what Reset all does, and the two answers. */
	private void renderConfirm(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int cardWidth = Math.min(CONFIRM_WIDTH, windowWidth - 24);
		List<FormattedCharSequence> lines = PaperUi.fit(font, Component.translatable(TEXT + "reset_all.confirm").getString(),
				cardWidth - 24, 3);
		int cardHeight = 12 + 10 + 6 + lines.size() * 10 + 10 + PaperUi.CONTROL_HEIGHT + 10;
		int cardX = (width - cardWidth) / 2;
		int cardY = (height - cardHeight) / 2;
		graphics.pose().pushPose();
		graphics.pose().translate(0F, 0F, CONFIRM_Z);
		graphics.fill(0, 0, width, height, 0x66101018);
		graphics.blitSprite(PaperUi.WINDOW, cardX, cardY, cardWidth, cardHeight);
		String title = PaperUi.oneLine(font, Component.translatable(TEXT + "reset_all.title").getString(), cardWidth - 24);
		Component bold = Component.literal(title).withStyle(ChatFormatting.BOLD);
		PaperUi.text(graphics, font, bold, cardX + (cardWidth - font.width(bold)) / 2, cardY + 12, PaperUi.INK);
		int textY = cardY + 12 + 10 + 6;
		for (FormattedCharSequence line : lines) {
			PaperUi.text(graphics, font, line, cardX + (cardWidth - font.width(line)) / 2, textY, PaperUi.INK_SOFT);
			textY += 10;
		}
		int buttonsWidth = confirmReset.getWidth() + 6 + confirmCancel.getWidth();
		int buttonX = cardX + (cardWidth - buttonsWidth) / 2;
		int buttonY = cardY + cardHeight - 10 - PaperUi.CONTROL_HEIGHT;
		confirmReset.setPosition(buttonX, buttonY);
		confirmCancel.setPosition(buttonX + confirmReset.getWidth() + 6, buttonY);
		confirmReset.render(graphics, mouseX, mouseY, partialTick);
		confirmCancel.render(graphics, mouseX, mouseY, partialTick);
		graphics.pose().popPose();
	}

	// a reset glyph's words at once, in the paper's tooltip
	private void renderTooltip() {
		if (tooltipNow == null) {
			return;
		}
		int wrap = Math.min(230, Math.max(120, width - 40));
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		for (int i = 0; i < tooltipNow.size(); i++) {
			int color = i == 0 ? PaperUi.INK : PaperUi.INK_SOFT;
			wrapped.addAll(CjkText.split(font, tooltipNow.get(i).copy().withColor(color & 0xFFFFFF), wrap));
		}
		setTooltipForNextRenderPass(wrapped, DefaultTooltipPositioner.INSTANCE, true);
		TooltipParams.set(TooltipParams.paperStyle(1));
	}
}
