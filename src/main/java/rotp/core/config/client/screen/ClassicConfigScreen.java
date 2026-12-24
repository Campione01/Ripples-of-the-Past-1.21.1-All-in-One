package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.client.AddonSettingsPages;
import rotp.core.client.itemrender.ItemIconModels;
import rotp.core.client.sound.resolvebgm.ResolveBgmChoice;
import rotp.core.client.sound.resolvebgm.ResolveBgmPreview;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.standskin.StandSkinsScreen;
import rotp.core.client.textsymbols.sprite.IconGlyphInfo;
import rotp.core.client.textsymbols.sprite.IconGlyphsCache;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.ResetConfirmScreen;
import rotp.core.client.ui.utils.ResetConfirmation;
import rotp.core.client.ui.utils.tooltip.MultiLineScreenTooltip;
import rotp.core.config.client.ClientModSettingsScreen;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.StandConfigCatalog;
import rotp.core.config.editor.StandConfigKeys;
import rotp.core.config.editor.client.ClassicConfigLayout;
import rotp.core.config.editor.client.ClassicConfigLayout.Category;
import rotp.core.config.editor.client.ClassicConfigLayout.Line;
import rotp.core.config.editor.client.ClassicConfigLayout.Tab;
import rotp.core.config.editor.client.ClassicEdits;
import rotp.core.config.editor.client.ClientConfigStore;
import rotp.core.config.editor.client.ConfigEditSession;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigStore.Access;
import rotp.core.config.editor.client.ConfigUnits;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandStats.StatWithValue;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * The classic look of the settings (ClientModSettings.uiStyle CLASSIC): the official ROTP 1.21.1 settings screen
 * (StandoByte's ClientModSettingsScreen and ConfigGuiHelper at 47ca1ce1), its layout, sizes and textures, over this port's
 * settings stores. As there, an edit waits for Apply, and leaving the tab, the mod, the Stand or the screen applies it;
 * Cancel drops it. Rows the official screen has no widget for get its own buttons: a list or a colour opens its editor.
 */
public final class ClassicConfigScreen extends Screen implements ConfigDialogParent {
	static final WidgetSprites SPRITES_BLUE = new WidgetSprites(JojoMod.resLoc("widget/button_blue"),
			ResourceLocation.withDefaultNamespace("widget/button_disabled"), JojoMod.resLoc("widget/button_blue_highlighted"));
	private static final WidgetSprites MOD_SPRITES = new WidgetSprites(JojoMod.resLoc("widget/button_pressable"),
			JojoMod.resLoc("widget/button_pressable_disabled"), JojoMod.resLoc("widget/button_pressable_highlighted"));
	private static final ResourceLocation MOD_SELECTED = JojoMod.resLoc("widget/button_pressable_selected");
	private static final String TEXT = "jojo_ripples.config.screen.";
	private static final SystemToast.SystemToastId NOTICE = new SystemToast.SystemToastId();
	private static final Map<ResourceLocation, Character> ICON_GLYPHS = new HashMap<>();

	private final @Nullable Screen lastScreen;
	private Tab tab;
	private String modId = ClassicConfigLayout.CORE;
	private @Nullable ResourceLocation stand;
	private @Nullable ClientConfigStore clientStore;
	private @Nullable ConfigEditSession serverStore;
	private final ClassicEdits edits = new ClassicEdits();
	private final StandViews standViews = new StandViews();
	private final List<GuiEventListener> configWidgets = new ArrayList<>();
	private Button applyButton;
	private Button cancelButton;
	private Button doneButton;
	private Button resetButton;
	private @Nullable ClassicWidgets.ButtonList modsList;
	private @Nullable ClassicWidgets.ButtonList settingsList;
	private @Nullable ClassicWidgets.ButtonList standsList;
	private double keptModsScroll;
	private double keptSettingsScroll;
	private double keptStandsScroll;
	private @Nullable Access builtFor;
	private int builtClient;
	private int builtServer;
	private boolean closing;

	public ClassicConfigScreen(@Nullable Screen lastScreen, Tab tab) {
		super(CommonComponents.EMPTY);
		this.lastScreen = lastScreen;
		this.tab = tab;
		ClassicWidgets.ScrollingButton.onScreenOpened();
	}

	static ClassicConfigScreen of(@Nullable Screen lastScreen, ModConfigScreen.Page page) {
		return new ClassicConfigScreen(lastScreen, Tab.ofPage(page.name()));
	}

	private ClientConfigStore clientStore() {
		if (clientStore == null) {
			clientStore = new ClientConfigStore();
		}
		return clientStore;
	}

	// the mods column asks the server's rows on every tab: a mod with only server rows is still a mod with settings
	private ConfigEditSession serverStore() {
		if (serverStore == null) {
			serverStore = ServerConfigStores.open();
		}
		return serverStore;
	}

	private ConfigStore tabStore() {
		return tab == Tab.CLIENT ? clientStore() : serverStore();
	}

	@Override
	public Screen screen() {
		return this;
	}

	@Override
	public ConfigStore store() {
		return tabStore();
	}

	/** The official's clientCanEditCommonConfig: the client's own rows always, the server's for a player who may. */
	boolean editable() {
		return tab == Tab.CLIENT || serverStore().access() == Access.EDITABLE;
	}

	@Nullable
	ConfigEntry entry(String key) {
		return tabStore().entry(key);
	}

	JsonElement shown(ConfigEntry entry) {
		return edits.shown(tabStore(), entry);
	}

	void edit(ConfigEntry entry, JsonElement value) {
		edits.edit(tabStore(), entry, value);
	}

	private List<ConfigEntry> entriesOf(Tab of) {
		return of == Tab.CLIENT ? clientStore().entries() : serverStore().entries();
	}

	private boolean hasTab(String mod, Tab of) {
		return ClassicConfigLayout.hasTab(mod, of, entriesOf(of))
				|| pages().stream().anyMatch(page -> page.id().getNamespace().equals(mod) && ClassicConfigLayout.pageTab(page.side()) == of);
	}

	/** The add-ons' own pages: a world's only while a world's settings are there. */
	private List<AddonSettingsPages.Page> pages() {
		List<AddonSettingsPages.Page> pages = new ArrayList<>(AddonSettingsPages.pages(ConfigEntry.Side.CLIENT));
		if (!serverStore().entries().isEmpty()) {
			pages.addAll(AddonSettingsPages.pages(ConfigEntry.Side.SERVER));
		}
		return pages;
	}

	// the page may save client settings of its own: they are read again on the way back
	private void openPage(AddonSettingsPages.Page page) {
		applyUnsavedChanges();
		if (clientStore != null && readNotice(clientStore)) {
			return;
		}
		Screen screen = AddonSettingsPages.open(page, this);
		if (screen != null) {
			clientStore = null;
			minecraft.setScreen(screen);
		}
	}

	private boolean switchMod(String mod) {
		Tab[] tabs = Tab.values();
		Tab candidate = tab;
		do {
			if (hasTab(mod, candidate)) {
				setConfigTab(mod, candidate);
				return true;
			}
			candidate = tabs[(candidate.ordinal() + 1) % tabs.length];
		}
		while (candidate != tab);
		return false;
	}

	private boolean switchTab(Tab to) {
		if (hasTab(modId, to)) {
			setConfigTab(modId, to);
			return true;
		}
		return false;
	}

	private void switchStand(ResourceLocation to) {
		if (tab == Tab.STANDS && !to.equals(stand)) {
			applyUnsavedChanges();
			stand = to;
			keptSettingsScroll = 0;
			keptStandsScroll = standsList != null ? standsList.getScrollAmount() : 0;
			updateConfigButtons();
		}
	}

	private void setConfigTab(String mod, Tab to) {
		if (!mod.equals(modId) || to != tab) {
			applyUnsavedChanges();
			modId = mod;
			tab = to;
			keptSettingsScroll = 0;
			keptStandsScroll = 0;
			updateConfigButtons();
		}
	}

	@Override
	public void onClose() {
		applyUnsavedChanges();
		// an edit refused on its way out (a client file that cannot be saved) is told now and keeps the screen open
		boolean refused = serverStore != null && readNotice(serverStore);
		if (clientStore != null && readNotice(clientStore) || refused) {
			return;
		}
		// the server's edits go one request at a time, and only while this screen ticks its store: it waits for the last
		// answer, as long as answers come (a request with none ends the wait with its notice, which keeps the screen open)
		if (serverStore != null && serverStore.busy()) {
			closing = true;
			return;
		}
		leave();
	}

	private void leave() {
		closing = false;
		minecraft.setScreen(lastScreen);
	}

	private void revertUnsavedChanges() {
		edits.cancel();
	}

	private void applyUnsavedChanges() {
		edits.apply(tabStore());
	}

	@Override
	protected void init() {
		addPermanentButtons();
		updateConfigButtons();
		builtFor = serverStore().access();
		builtClient = clientStore().entries().size();
		builtServer = serverStore().entries().size();
	}

	// a dialog's return or a store's answer builds the screen anew: the lists keep their place
	private void keepScrolls() {
		keptModsScroll = modsList != null ? modsList.getScrollAmount() : keptModsScroll;
		keptSettingsScroll = settingsList != null ? settingsList.getScrollAmount() : keptSettingsScroll;
		keptStandsScroll = standsList != null ? standsList.getScrollAmount() : keptStandsScroll;
	}

	@Override
	protected void rebuildWidgets() {
		keepScrolls();
		super.rebuildWidgets();
	}

	@Override
	public void resize(Minecraft minecraft, int width, int height) {
		keepScrolls();
		super.resize(minecraft, width, height);
	}

	@Override
	public void removed() {
		keepScrolls();
		// a Resolve music preview is this screen's: it ends with it, and the game's music comes back
		ResolveBgmPreview.stop();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean canEdit = editable();
		boolean unsaved = canEdit && edits.hasChanges(tabStore());
		applyButton.visible = unsaved;
		cancelButton.visible = unsaved;
		doneButton.visible = !unsaved;
		resetButton.visible = !unsaved;
		if (resetButton.visible) {
			resetButton.active = canEdit && viewModified();
		}
		super.render(graphics, mouseX, mouseY, partialTick);
	}

	private Predicate<ConfigEntry> inView() {
		String mod = modId;
		Tab of = tab;
		ResourceLocation standOf = stand;
		return entry -> ClassicConfigLayout.inView(entry, mod, of, standOf);
	}

	// the official's "not at its defaults": a Stands tab with no Stand chosen has nothing to reset
	private boolean viewModified() {
		if (tab == Tab.STANDS && stand == null) {
			return false;
		}
		Predicate<ConfigEntry> inView = inView();
		return tabStore().entries().stream().anyMatch(entry -> inView.test(entry) && ConfigWidgetRules.isModified(entry));
	}

	private void addPermanentButtons() {
		int upperButtonWidth = Math.min(width / 4 - 10, 100);
		addRenderableWidget(new TabButton(Button.builder(Component.translatable(TEXT + "page.client"), button -> switchTab(Tab.CLIENT))
				.bounds((width - upperButtonWidth * 3) / 2 - 5, 4, upperButtonWidth, 20), Tab.CLIENT));
		addRenderableWidget(new TabButton(Button.builder(Component.translatable(TEXT + "page.gameplay"), button -> switchTab(Tab.COMMON))
				.bounds((width - upperButtonWidth) / 2, 4, upperButtonWidth, 20), Tab.COMMON));
		addRenderableWidget(new TabButton(Button.builder(Component.translatable(TEXT + "page.stands"), button -> switchTab(Tab.STANDS))
				.bounds((width + upperButtonWidth) / 2 + 5, 4, upperButtonWidth, 20), Tab.STANDS));

		int lowerButtonWidth = Math.min((width - 80) / 2, 150);
		applyButton = addRenderableWidget(Button.builder(Component.translatable("jojo_ripples.config.apply"), button -> applyUnsavedChanges())
				.bounds(width / 2 - 5 - lowerButtonWidth, height - 26, lowerButtonWidth, 20).build());
		cancelButton = addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> revertUnsavedChanges())
				.bounds(width / 2 + 5, height - 26, lowerButtonWidth, 20).build());
		doneButton = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds(width / 2 - 50, height - 26, 100, 20).build());
		resetButton = addRenderableWidget(Button.builder(Component.translatable("jojo_ripples.config.reset"), button -> confirmReset())
				.bounds(width - 66, height - 26, 60, 20).build());

		modsList = new ClassicWidgets.ButtonList(minecraft, 0, 33, 30, height - 66, 18);
		for (String mod : ClassicConfigLayout.mods(clientStore().entries(), serverStore().entries(),
				pages().stream().map(page -> page.id().getNamespace()).toList())) {
			modsList.addEntry(new ClassicWidgets.Row().add(new ModButton(mod), 0, 0));
		}
		modsList.setScrollAmount(keptModsScroll);
		addRenderableWidget(modsList);
	}

	// Reset asks first in both looks; the reset is of what this tab shows, the mod's rows or the chosen Stand's
	private void confirmReset() {
		ConfigStore store = tabStore();
		Predicate<ConfigEntry> inView = inView();
		ResetConfirmation.ask(answer -> minecraft.setScreen(new ResetConfirmScreen(this, Component.translatable(ConfigResetGuard.TITLE),
				Component.translatable(TEXT + "reset_tab.confirm"), answer)), () -> {
					edits.cancel();
					store.resetAll(inView, null);
				});
	}

	private void addConfigWidget(ClassicWidgets.ButtonList list) {
		configWidgets.add(addRenderableWidget(list));
	}

	private void clearConfigWidgets() {
		for (GuiEventListener widget : configWidgets) {
			removeWidget(widget);
		}
		configWidgets.clear();
		settingsList = null;
		standsList = null;
	}

	@Override
	protected void clearWidgets() {
		super.clearWidgets();
		configWidgets.clear();
		modsList = null;
		settingsList = null;
		standsList = null;
	}

	private void updateConfigButtons() {
		clearConfigWidgets();
		if (tab == Tab.STANDS) {
			addStandsList();
			if (stand != null && ClassicConfigLayout.stands(modId, serverStore().entries()).contains(stand)) {
				addStandSettingsList(stand);
			}
		}
		else {
			addModSettingsList();
		}
	}

	private void addModSettingsList() {
		settingsList = new ClassicWidgets.ButtonList(minecraft, 30, 33, width - 30, height - 66, 25);
		Grid grid = new Grid(settingsList);
		grid.pages(pages().stream().filter(page -> page.id().getNamespace().equals(modId) && ClassicConfigLayout.pageTab(page.side()) == tab).toList());
		for (Category category : ClassicConfigLayout.categories(modId, tab, tabStore().entries())) {
			Component title = categoryTitle(category);
			if (title != null) {
				grid.title(title, -15 + settingsList.getWidth() / 2);
			}
			ClassicConfigLayout.lines(category, modId, tab).forEach(grid::line);
		}
		settingsList.setScrollAmount(keptSettingsScroll);
		addConfigWidget(settingsList);
	}

	private @Nullable Component categoryTitle(Category category) {
		if (category.section() != null) {
			return Component.translatableWithFallback(ConfigWidgetRules.SECTION_TEXT + category.section(),
					ConfigWidgetRules.fallbackName(category.section()));
		}
		if (category.group() == null || category.group().isEmpty()) {
			return null;
		}
		return Component.literal(PaperUi.groupName(modId, category.group()));
	}

	private void addStandsList() {
		standsList = new ClassicWidgets.ButtonList(minecraft, width - 50, 33, 50, height - 66, 18);
		List<ResourceLocation> stands = new ArrayList<>(ClassicConfigLayout.stands(modId, serverStore().entries()));
		stands.sort(REGISTRY_ORDER);
		for (ResourceLocation id : stands) {
			standsList.addEntry(new ClassicWidgets.Row().add(new StandButton(id), 20, 0));
		}
		standsList.setScrollAmount(keptStandsScroll);
		addConfigWidget(standsList);
	}

	// the official lists a mod's Stands as their configs were registered: the Stands' own registry order
	private static final Comparator<ResourceLocation> REGISTRY_ORDER = Comparator
			.comparingInt((ResourceLocation id) -> {
				StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(id);
				return type != null ? JojoRegistries.DEFAULT_STANDS_REG.getId(type) : Integer.MAX_VALUE;
			})
			.thenComparing(ResourceLocation::toString);

	private void addStandSettingsList(ResourceLocation standId) {
		settingsList = new ClassicWidgets.ButtonList(minecraft, 30, 33, width - 80, height - 66, 25);
		int listWidth = settingsList.getWidth();
		ClassicConfigLayout.StandRows rows = ClassicConfigLayout.standRows(standId, serverStore().entries());
		StandViews.View view = standViews.view(standId);

		ClassicWidgets.Row title = new ClassicWidgets.Row();
		title.addPiece(new ClassicWidgets.TextLine(Component.translatable("jojo_ripples.stand_config.stand_stats"),
				ClassicWidgets.Align.CENTER, ClassicWidgets.GRAY), listWidth / 2 + 10, 0);
		ClassicStandStats.StandName name = ClassicStandStats.StandName.of(view.name(), standId, view.icon());
		title.addPiece(name, Math.max(listWidth / 2 - font.width(name.line) - 100, 2), 0);
		settingsList.addEntry(title);
		settingsList.addAlwaysRendered(new ClassicStandStats.Hexagon(standId, JojoRegistries.DEFAULT_STANDS_REG.get(standId), this::statShown),
				Math.min(-1 + listWidth / 2, listWidth - 154), 7);

		for (ConfigEntry stat : rows.stats()) {
			addStatField(settingsList, stat);
		}
		Grid grid = new Grid(settingsList);
		for (Category group : rows.groups()) {
			grid.title(Component.translatableWithFallback(StandConfigCatalog.TEXT + "group." + group.group(),
					ConfigWidgetRules.fallbackName(group.group())), listWidth / 2 + 10);
			ClassicConfigLayout.lines(group, modId, tab).forEach(grid::line);
		}
		settingsList.setScrollAmount(keptSettingsScroll);
		addConfigWidget(settingsList);
	}

	// what the hexagon draws: each stat as its field shows it
	private @Nullable Double statShown(StatWithValue stat) {
		if (stand == null) {
			return null;
		}
		ConfigEntry entry = serverStore().entry(StandConfigKeys.key(stand, stat.nameInJson()));
		if (entry == null) {
			return null;
		}
		JsonElement value = shown(entry);
		return value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsDouble() : null;
	}

	private void addStatField(ClassicWidgets.ButtonList list, ConfigEntry entry) {
		Component statName = PaperUi.label(entry);
		ClassicNumberBox field = new ClassicNumberBox(this, entry, 67, statName, true);
		MultiLineScreenTooltip tooltip = tooltipOf(entry);
		list.addEntry(new ClassicWidgets.Row()
				.add(field, list.getWidth() / 2 - 73, 0)
				.addPiece(new ClassicWidgets.TextLine(statName, ClassicWidgets.Align.RIGHT, ClassicWidgets.WHITE) {
					@Override
					protected void renderTooltip(Screen screen) {
						tooltip.setTitle(valueTitle(entry, statName, field.getValue(), field.showsNoLimit()));
						screen.setTooltipForNextRenderPass(tooltip, DefaultTooltipPositioner.INSTANCE, true);
					}
				}, -78 + list.getWidth() / 2, 6));
	}

	/**
	 * The bold first line of a field's tooltip: its name and the value typed, in the unit the field reads; for a box empty
	 * for no limit, its hint's words with no unit.
	 */
	private static Component valueTitle(ConfigEntry entry, Component name, String typed, boolean noLimit) {
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		Component value = noLimit ? Component.translatableWithFallback(ClassicNumberBox.NO_LIMIT, "No limit")
				: unit == ConfigUnits.Unit.NONE ? Component.literal(typed)
				: Component.translatableWithFallback(ConfigUnits.textKey(unit), ConfigUnits.fallback(unit), typed);
		return Component.translatable("options.generic_value", name, value).withStyle(ChatFormatting.BOLD);
	}

	private static MultiLineScreenTooltip tooltipOf(ConfigEntry entry) {
		String body = ConfigTooltips.smallText(entry);
		return body.isBlank() ? new MultiLineScreenTooltip(CommonComponents.EMPTY)
				: new MultiLineScreenTooltip(CommonComponents.EMPTY, Component.literal(body));
	}

	/** The official's icon glyph before a name: one glyph per icon, as ConfigGuiHelper.prependIcon keeps them. */
	private static Component withIcon(ConfigEntry entry, Component name) {
		String icon = ConfigWidgetRules.iconName(entry);
		if (icon == null) {
			return name;
		}
		ResourceLocation path = ClientModSettingsScreen.toIconPath(icon);
		char glyph = ICON_GLYPHS.computeIfAbsent(path,
				file -> IconGlyphsCache.makeCharCodeFor(new IconGlyphInfo(new GuiIcon(file, 16, 16), 16, 16, 0, -4, 4)));
		return Component.literal(String.valueOf(glyph)).append(name);
	}

	/** ConfigGuiHelper's rows: a gray title, buttons two to a line at the official's places, a field on a line of its own. */
	private final class Grid {
		private final ClassicWidgets.ButtonList list;

		Grid(ClassicWidgets.ButtonList list) {
			this.list = list;
		}

		void title(Component title, int x) {
			list.addEntry(new ClassicWidgets.Row().addPiece(new ClassicWidgets.TextLine(title, ClassicWidgets.Align.CENTER,
					ClassicWidgets.GRAY), x, 12));
		}

		private int buttonWidth() {
			return Math.min((width - 80) / 2, 150);
		}

		private int slotX(int slot) {
			return slot == 0 ? width / 2 - 35 - buttonWidth() : width / 2 - 25;
		}

		/** The mod's own pages, two buttons to a line, each with its small text in its tooltip as a setting's button has. */
		void pages(List<AddonSettingsPages.Page> pages) {
			ClassicWidgets.Row row = null;
			for (AddonSettingsPages.Page page : pages) {
				if (row == null || row.size() == 2) {
					row = new ClassicWidgets.Row();
					list.addEntry(row);
				}
				Button.Builder button = Button.builder(page.name(), pressed -> openPage(page)).bounds(0, 0, buttonWidth(), 20);
				if (!page.smallText().getString().isBlank()) {
					button.tooltip(Tooltip.create(page.name().copy().withStyle(ChatFormatting.BOLD).append("\n")
							.append(page.smallText().copy().withStyle(style -> style.withBold(false)))));
				}
				row.add(button.build(), slotX(row.size()), 2);
			}
		}

		void line(Line line) {
			switch (line.kind()) {
				case BUTTONS -> {
					ClassicWidgets.Row row = new ClassicWidgets.Row();
					for (ConfigEntry cell : line.cells()) {
						OptionButton button = new OptionButton(cell, buttonWidth());
						if (row.size() == 0) {
							button.setAlign(ClassicWidgets.Align.RIGHT);
						}
						row.add(button, slotX(row.size()), 2);
					}
					list.addEntry(row);
				}
				case FIELD -> field(line.cells().getFirst());
				case RESOLVE_BGM -> resolveBgm();
				case HUD_LAYOUT -> list.addEntry(new ClassicWidgets.Row().add(Button.builder(
						Component.translatable("jojo_ripples.hud_layout.title"), button -> {
							applyUnsavedChanges();
							minecraft.setScreen(new HudLayoutScreen(ClassicConfigScreen.this));
						}).bounds(0, 0, buttonWidth(), 20).build(), slotX(0), 2));
				case STAND_SKIN_PRESETS -> list.addEntry(new ClassicWidgets.Row().add(Button.builder(
						StandSkinsScreen.presetsTitle(), button -> {
							applyUnsavedChanges();
							minecraft.setScreen(StandSkinsScreen.browse(minecraft.player != null ? PowerClass.STAND.get(minecraft.player) : null,
									JojoMenuTabs.SETTINGS_STAND_SKINS, ClassicConfigScreen.this));
						}).bounds(0, 0, buttonWidth(), 20).build(), slotX(0), 2));
			}
		}

		// ConfigGuiHelper.addNumericField; a text setting takes the right button's place
		private void field(ConfigEntry entry) {
			Component name = PaperUi.label(entry);
			Component nameWithIcon = withIcon(entry, name);
			int buttonsWidth = buttonWidth();
			int leftButtonsX0 = width / 2 - 35 - buttonsWidth;
			int rightButtonsX0 = width / 2 - 25;
			int offsetFromRightButtonToRightEdge = width - rightButtonsX0 + buttonsWidth;
			boolean text = entry.kind() == ConfigEntry.Kind.STRING;
			ClassicNumberBox field = new ClassicNumberBox(ClassicConfigScreen.this, entry, text ? buttonsWidth : 70, nameWithIcon, false);
			MultiLineScreenTooltip tooltip = tooltipOf(entry);
			ClassicWidgets.Row row = new ClassicWidgets.Row();
			row.addPiece(new ClassicWidgets.TextLine(nameWithIcon, ClassicWidgets.Align.LEFT, ClassicWidgets.WHITE) {
				@Override
				protected void renderTooltip(Screen screen) {
					tooltip.setTitle(valueTitle(entry, nameWithIcon, field.getValue(), field.showsNoLimit()));
					screen.setTooltipForNextRenderPass(tooltip, DefaultTooltipPositioner.INSTANCE, true);
				}
			}, leftButtonsX0, 6);
			row.add(field, text ? rightButtonsX0 : offsetFromRightButtonToRightEdge - field.getWidth() - 50, 0);
			list.addEntry(row);
		}

		// under the Resolve music's button: its folder, and a preview of the file chosen at the volume set
		private void resolveBgm() {
			java.nio.file.Path where = ResolveBgmChoice.gameFolder();
			Button folder = Button.builder(Component.translatable(TEXT + "resolve_bgm.open_folder"), button -> ResolveBgmPreview.openFolder())
					.bounds(0, 0, buttonWidth(), 20).tooltip(where != null ? Tooltip.create(Component.literal(where.toString())) : null).build();
			Button preview = new Button(Button.builder(Component.translatable(TEXT + "resolve_bgm.preview"), button -> togglePreview())
					.bounds(0, 0, buttonWidth(), 20)) {
				@Override
				protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
					String chosen = chosenBgm();
					active = ResolveBgmChoice.isFileName(chosen);
					setMessage(Component.translatable(TEXT + "resolve_bgm." + (ResolveBgmPreview.isPlaying(chosen) ? "stop" : "preview")));
					setTooltip(chosen.equals(ResolveBgmPreview.failed())
							? Tooltip.create(Component.translatable(TEXT + "resolve_bgm.cannot_play", chosen))
							: ResolveBgmPreview.muted(chosen, previewVolume()) ? Tooltip.create(Component.translatable(TEXT + "resolve_bgm.muted")) : null);
					super.renderWidget(graphics, mouseX, mouseY, partialTick);
				}
			};
			list.addEntry(new ClassicWidgets.Row().add(folder, slotX(0), 2).add(preview, slotX(1), 2));
		}
	}

	private String chosenBgm() {
		ConfigEntry entry = clientStore().entry(ResolveBgmChoice.KEY);
		JsonElement value = entry != null ? edits.shown(clientStore(), entry) : null;
		return value != null && value.isJsonPrimitive() ? value.getAsString() : ResolveBgmChoice.STAND_OST;
	}

	private void togglePreview() {
		String chosen = chosenBgm();
		if (ResolveBgmPreview.isPlaying(chosen)) {
			ResolveBgmPreview.stop();
			return;
		}
		ResolveBgmPreview.play(chosen, previewVolume());
	}

	private float previewVolume() {
		ConfigEntry volume = clientStore().entry(ResolveBgmChoice.VOLUME_KEY);
		JsonElement percent = volume != null ? edits.shown(clientStore(), volume) : null;
		return (percent != null && percent.isJsonPrimitive() ? percent.getAsInt() : ResolveBgmChoice.DEFAULT_VOLUME) / 100.0F;
	}

	private void openEditor(ConfigEntry entry) {
		minecraft.setScreen(SettingEditorHost.editor(this, tabStore(), entry));
	}

	@Override
	public void tick() {
		long now = Util.getMillis();
		stepStores(now);
		if (!ConfigLook.classic() && !closing && (serverStore == null || !serverStore.busy())) {
			// the look was switched back: the new screen takes over on the same tab
			minecraft.setScreen(new ModConfigScreen(lastScreen, ModConfigScreen.Page.valueOf(tab.page())));
			return;
		}
		if (builtFor != serverStore().access() || builtClient != clientStore().entries().size() || builtServer != serverStore().entries().size()) {
			rebuildWidgets();
		}
		// closing again: an edit made while it waited goes too
		if (closing && !serverStore().busy()) {
			onClose();
		}
	}

	@Override
	public void stepStores(long now) {
		if (serverStore != null) {
			serverStore.tick(now);
			readNotice(serverStore);
		}
		if (clientStore != null) {
			clientStore.tick(now);
			readNotice(clientStore);
		}
	}

	// the official screen says nothing of a saved edit; a refused one is told in a toast and keeps the screen open
	private boolean readNotice(ConfigStore source) {
		ConfigStore.Notice notice = source.takeNotice();
		if (notice != null && notice.severity() == ConfigStore.Severity.ERROR) {
			closing = false;
			setStatus(Component.translatable(notice.textKey(), notice.args().toArray()), true);
			return true;
		}
		return false;
	}

	@Override
	public void setStatus(Component text, boolean error) {
		if (error) {
			SystemToast.addOrUpdate(minecraft.getToasts(), NOTICE, text, null);
		}
	}

	@Override
	public void renderBehindDialog(GuiGraphics graphics, float partialTick) {
		render(graphics, -1, -1, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return lastScreen != null;
	}

	/** ConfigTypeButton: blue while its tab is shown, inactive for a mod without that tab's rows. */
	private final class TabButton extends Button {
		private final Tab of;

		TabButton(Button.Builder builder, Tab of) {
			super(builder);
			this.of = of;
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			active = hasTab(modId, of);
			graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
			RenderSystem.enableBlend();
			RenderSystem.enableDepthTest();
			WidgetSprites sprites = of == tab ? SPRITES_BLUE : SPRITES;
			graphics.blitSprite(sprites.get(active, isHoveredOrFocused()), getX(), getY(), getWidth(), getHeight());
			graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
			renderString(graphics, minecraft.font, getFGColor() | Mth.ceil(alpha * 255.0F) << 24);
		}
	}

	/** SelectModButton: the mod's icon, the pressed sprite while its settings are shown. */
	private final class ModButton extends ClassicWidgets.ImageButton {
		private final String mod;

		ModButton(String mod) {
			super(-1, -1, 18, 18, decoration(mod), button -> {
				if (!mod.equals(modId)) {
					switchMod(mod);
				}
			}, Tooltip.create(modTitle(mod)), modTitle(mod));
			this.mod = mod;
		}

		@Override
		protected ResourceLocation pickSprite() {
			return mod.equals(modId) ? MOD_SELECTED : MOD_SPRITES.get(active, isHoveredOrFocused());
		}
	}

	private static Component modTitle(String mod) {
		return Component.translatableWithFallback(mod + ".config.title", PaperUi.blockName(mod));
	}

	// the core's logo item; an add-on registers no icon here, so its first Stand's stands in, else its own first item, else
	// the first letter of its name (ClassicConfigLayout.modMark)
	private static ClassicWidgets.Decoration decoration(String mod) {
		GuiIcon stand = mod.equals(ClassicConfigLayout.CORE) ? null : standIcon(mod);
		ItemStack item = mod.equals(ClassicConfigLayout.CORE) || stand != null ? ItemStack.EMPTY : firstItem(mod);
		return switch (ClassicConfigLayout.modMark(mod, stand != null, !item.isEmpty())) {
			case LOGO -> ClassicWidgets.Decoration.item(ItemIconModels.makeIconItem(ItemIconModels.MOD_LOGO));
			case STAND -> ClassicWidgets.Decoration.icon(stand);
			case ITEM -> ClassicWidgets.Decoration.item(item);
			case NAME -> ClassicWidgets.Decoration.text(Component.literal(
					ClassicConfigLayout.nameMark(modTitle(mod).getString(), mod)));
		};
	}

	private static @Nullable GuiIcon standIcon(String mod) {
		StandSkinsLoader skins = StandSkinsLoader.getInstance();
		if (skins == null) {
			return null;
		}
		return JojoRegistries.DEFAULT_STANDS_REG.stream().filter(type -> type.getId().getNamespace().equals(mod))
				.map(type -> skins.getDefaultSkin(type.getId())).filter(skin -> skin != null && skin.getStandIcon() != null)
				.findFirst().map(skin -> skin.getStandIcon()).orElse(null);
	}

	/** The add-on's first item in the order it registered them. */
	private static ItemStack firstItem(String mod) {
		for (Item item : BuiltInRegistries.ITEM) {
			if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(mod)) {
				return new ItemStack(item);
			}
		}
		return ItemStack.EMPTY;
	}

	/** StandSelectionButton: the Stand's icon, blue while its settings are shown. */
	private final class StandButton extends ClassicWidgets.ImageButton {
		private final ResourceLocation id;

		StandButton(ResourceLocation id) {
			this(id, standViews.view(id));
		}

		private StandButton(ResourceLocation id, StandViews.View view) {
			super(-1, -1, 18, 18, view.icon() != null ? ClassicWidgets.Decoration.icon(view.icon()) : null,
					button -> switchStand(id), Tooltip.create(view.name()), view.name());
			this.id = id;
		}

		@Override
		protected WidgetSprites sprites() {
			return id.equals(stand) ? SPRITES_BLUE : SPRITES;
		}
	}

	/** ConfigButton: a switch or a choice reads "Name: value" and a click turns it; a list or a colour opens its editor. */
	private final class OptionButton extends ClassicWidgets.ScrollingButton {
		private final String key;
		private final Component name;
		private final MultiLineScreenTooltip tooltip;
		private @Nullable JsonElement shownBefore;

		OptionButton(ConfigEntry entry, int width) {
			super(-1, -1, width, 20, CommonComponents.EMPTY, button -> ((OptionButton) button).press());
			this.key = entry.key();
			this.name = withIcon(entry, PaperUi.label(entry));
			this.tooltip = tooltipOf(entry);
			shownBefore = shown(entry);
			updateMessage(entry, shownBefore);
		}

		private void press() {
			ConfigEntry entry = entry(key);
			if (entry == null) {
				return;
			}
			JsonElement value = shown(entry);
			switch (ConfigWidgetRules.widgetKind(entry)) {
				case TOGGLE -> edit(entry, new JsonPrimitive(!value.getAsBoolean()));
				case CYCLE -> edit(entry, new JsonPrimitive(ConfigWidgetRules.nextChoice(entry, value, 1)));
				default -> openEditor(entry);
			}
		}

		private void updateMessage(ConfigEntry entry, JsonElement value) {
			MutableComponent message = switch (ConfigWidgetRules.widgetKind(entry)) {
				case TOGGLE -> CommonComponents.optionStatus(name, value.getAsBoolean());
				case CYCLE -> Component.translatable("options.generic_value", name,
						PaperUi.optionText(entry, ConfigWidgetRules.shownChoice(entry, value)));
				default -> Component.translatable("options.generic_value", name, PaperUi.valueText(entry, value));
			};
			setMessage(message);
			tooltip.setTitle(message.copy().withStyle(ChatFormatting.BOLD));
			// with no small text under it the title only repeats a button that shows its whole text; the official's own
			// settings, those with its icon, keep the box they have there
			boolean repeats = ConfigWidgetRules.iconName(entry) == null && tooltip.body.isEmpty() && !cutsText(font, TEXT_MARGIN);
			setTooltip(repeats ? null : tooltip);
		}

		@Override
		public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			ConfigEntry entry = entry(key);
			active = entry != null && editable();
			if (entry != null) {
				JsonElement value = shown(entry);
				if (!value.equals(shownBefore)) {
					shownBefore = value;
					updateMessage(entry, value);
				}
			}
			super.renderWidget(graphics, mouseX, mouseY, partialTick);
		}
	}
}
