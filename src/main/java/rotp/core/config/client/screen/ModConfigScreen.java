package rotp.core.config.client.screen;

import rotp.core.api.client.AddonSettingsPages;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.HoverTip;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuTab;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.sound.resolvebgm.ResolveBgmPreview;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.config.client.screen.PaperUi.Glyph;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.CoreConfigPresets;
import rotp.core.config.editor.StandConfigCatalog;
import rotp.core.config.editor.client.ClientConfigEditor;
import rotp.core.config.editor.client.ClientConfigStore;
import rotp.core.config.editor.client.ConfigEditSession;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigStore.Access;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.config.editor.client.StandConfigBindings;
import rotp.core.config.editor.client.StandsPageStore;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.OptionalText;

/**
 * The mod's settings: the client's own, and the server's gameplay values. A sheet of the JoJo menu's paper, wider than
 * its other pages because each row carries a name, a control and a reset. Every change is sent at once, so the only
 * edit that can be lost is one still in hand, and closing sends that first.
 */
public final class ModConfigScreen extends Screen implements IJojoMenuScreen, ConfigScreenHost, ConfigDialogParent {
	/** The Stands page holds the Stands' rows of both stores: the server's, and the client's own a Stand's card shows. */
	public enum Page { CLIENT, GAMEPLAY, STANDS }

	private static final String TEXT = "jojo_ripples.config.screen.";
	private static final int MAX_WIDTH = 480;
	private static final int MAX_HEIGHT = 380;
	private static final int SIDE_TABS = 60;
	private static final int HEADER = 21;
	private static final int FOOTER = 26;
	private static final long OK_NOTICE_MILLIS = 2500;
	private static final long ERROR_NOTICE_MILLIS = 7000;
	// what is folded stays folded while the game runs: the advanced drawers (the aura's and body size's fine tuning) start folded
	private static final Set<String> COLLAPSED = new HashSet<>(ConfigWidgetRules.drawerIds());
	// an add-on's block is the other way round: hundreds of rows start folded, and what was opened stays open
	private static final Set<String> OPEN_BLOCKS = new HashSet<>();
	private static final int TOOLBAR = 22;
	// the Stands page's search and part filter stay while the game runs, as the folds do
	private static String standSearch = "";
	private static @Nullable String standPart;
	// the Client and Gameplay pages' searches, each its own
	private static final Map<Page, String> PAGE_SEARCH = new java.util.EnumMap<>(Page.class);

	private final @Nullable Screen lastScreen;
	private final Map<Page, Double> scrollByPage = new HashMap<>();
	private final Map<String, Long> refusedAt = new HashMap<>();
	private Page page;
	private @Nullable ClientConfigStore clientStore;
	private @Nullable ConfigEditSession serverStore;
	private @Nullable StandsPageStore standsStore;
	private @Nullable Set<ResourceLocation> clientStands;
	private @Nullable ConfigRowList list;
	private PaperAction resetAll;
	private PaperAction retry;
	private int windowWidth = DEFAULT_WIDTH;
	private int windowHeight = DEFAULT_HEIGHT;
	private final StandViews standViews = new StandViews();
	private @Nullable ConfigControls.PaperField searchBox;
	private @Nullable PaperAction partButton;
	private Access builtFor;
	private int builtEntries;
	private boolean focusedOnce;
	/** The page whose kept search the player has been shown; a rebuild while he types does not select it again. */
	private @Nullable Page searchShownOn;
	private @Nullable Component statusText;
	private int statusColor;
	private long statusUntil;
	private boolean closing;
	private @Nullable List<Component> tooltipNow;
	private final HoverTip hoverTip = HoverTip.onPaper();

	public ModConfigScreen(@Nullable Screen lastScreen, Page page) {
		super(Component.translatable(TEXT + "title"));
		this.lastScreen = lastScreen;
		this.page = page;
	}

	@Nullable
	Screen lastScreen() {
		return lastScreen;
	}

	Page page() {
		return page;
	}

	@Override
	public Screen screen() {
		return this;
	}

	@Override
	public ConfigStore store() {
		return switch (page) {
			case CLIENT -> clientStore();
			case GAMEPLAY -> serverStore();
			case STANDS -> standsStore();
		};
	}

	private StandsPageStore standsStore() {
		if (standsStore == null) {
			// a client row's place depends on the client's Stands alone, which do not change while the screen is open
			StandConfigBindings.Stands cards = new StandConfigBindings.Stands(Set.of(), clientStands());
			standsStore = new StandsPageStore(serverStore(), clientStore(), entry -> ConfigWidgetRules.isOnStandsPage(entry, cards));
		}
		return standsStore;
	}

	/** The store a row of this page is read from and written to. */
	private ConfigStore storeOf(String key) {
		return store() instanceof StandsPageStore stands ? stands.storeFor(key) : store();
	}

	private ClientConfigStore clientStore() {
		if (clientStore == null) {
			clientStore = new ClientConfigStore();
		}
		return clientStore;
	}

	ConfigEditSession serverStore() {
		if (serverStore == null) {
			serverStore = ServerConfigStores.open();
		}
		return serverStore;
	}

	@Override
	public net.minecraft.client.gui.Font font() {
		return font;
	}

	@Override
	public boolean editable() {
		return store().access() == Access.EDITABLE;
	}

	@Override
	public boolean editable(String key) {
		return storeOf(key).access() == Access.EDITABLE;
	}

	// the interface centres its own fixed size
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
		return switch (page) {
			case CLIENT -> JojoMenuTabs.SETTINGS_CLIENT;
			case GAMEPLAY -> JojoMenuTabs.SETTINGS_GAMEPLAY;
			case STANDS -> JojoMenuTabs.SETTINGS_STANDS;
		};
	}

	@Override
	public StandConfigBindings.Stands stands() {
		// the Client page asks no server: its rows are the client's alone
		Set<ResourceLocation> server = page == Page.CLIENT ? Set.of() : ConfigWidgetRules.standIds(serverStore().entries());
		return new StandConfigBindings.Stands(server, clientStands());
	}

	/** The Stands this game has: a client row of one goes to its card, whatever the server says. */
	private Set<ResourceLocation> clientStands() {
		if (clientStands == null) {
			clientStands = StandConfigCatalog.stands().stream().map(StandType::getId).collect(java.util.stream.Collectors.toUnmodifiableSet());
		}
		return clientStands;
	}

	/** The rows this page shows: the server's store holds the Gameplay and the Stands page alike. */
	private Predicate<ConfigEntry> onPage() {
		StandConfigBindings.Stands stands = stands();
		return page == Page.STANDS ? entry -> ConfigWidgetRules.isOnStandsPage(entry, stands)
				: entry -> !ConfigWidgetRules.isOnStandsPage(entry, stands);
	}

	private int headerHeight() {
		return HEADER;
	}

	private @Nullable Component bandMessage() {
		return switch (store().access()) {
			case READ_ONLY -> Component.translatable(TEXT + "read_only.not_op");
			case NO_WORLD -> Component.translatable(TEXT + "read_only.no_world");
			// the Stands page can have the client's rows while the server's are not there: the band says why
			case LOADING, UNSUPPORTED, NO_ANSWER -> store().entries().isEmpty() ? null : Component.translatable(TEXT + emptyKey());
			default -> null;
		};
	}

	private String emptyKey() {
		return switch (store().access()) {
			case LOADING -> "loading";
			case UNSUPPORTED -> "unsupported";
			default -> "no_answer";
		};
	}

	private int bandHeight() {
		Component band = bandMessage();
		if (band == null) {
			return 0;
		}
		return PaperUi.fit(font, band.getString(), windowWidth - 36, 2).size() == 1 ? 15 : 25;
	}

	@Override
	protected void init() {
		windowWidth = Math.max(180, Math.min(MAX_WIDTH, width - SIDE_TABS));
		windowHeight = Math.min(MAX_HEIGHT, height - 8);
		int x = getWindowX(this);
		int y = getWindowY(this);
		double scroll = list != null ? list.getScrollAmount() : scrollByPage.getOrDefault(page, 0D);

		int listY = y + headerHeight() + bandHeight();
		searchBox = null;
		partButton = null;
		if (page == Page.STANDS) {
			addStandsToolbar(x, listY);
		}
		else {
			addSearchToolbar(x, listY);
		}
		listY += TOOLBAR;
		int listHeight = Math.max(PaperUi.ROW_HEIGHT, y + windowHeight - FOOTER - listY);
		list = addRenderableWidget(new ConfigRowList(minecraft, this, x + 2, listY, windowWidth - 4, listHeight));

		int buttonY = y + windowHeight - FOOTER + 5;
		int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
		addRenderableWidget(new PaperAction(x + windowWidth - 9 - doneWidth, buttonY, doneWidth, PaperUi.CONTROL_HEIGHT,
				CommonComponents.GUI_DONE, button -> onClose()));
		Component resetText = Component.translatable(TEXT + "reset_all");
		resetAll = addRenderableWidget(new PaperAction(x + 9, buttonY, Math.max(50, font.width(resetText) + 16), PaperUi.CONTROL_HEIGHT,
				resetText, button -> confirmResetAll()));
		Component retryText = Component.translatable(TEXT + "retry");
		retry = addRenderableWidget(new PaperAction(x + 9, buttonY, Math.max(50, font.width(retryText) + 16), PaperUi.CONTROL_HEIGHT,
				retryText, button -> serverStore().retry(Util.getMillis())));

		rebuildRows();
		list.setScrollAmount(scroll);
		builtFor = store().access();
		builtEntries = store().entries().size();
	}

	private void rebuildRows() {
		if (page == Page.STANDS) {
			list.rebuildStands(OPEN_BLOCKS, standViews, standSearch, standPart);
			if (partButton != null) {
				showPart();
			}
		}
		else {
			list.rebuild(page == Page.CLIENT ? ConfigEntry.Side.CLIENT : ConfigEntry.Side.SERVER, COLLAPSED, OPEN_BLOCKS,
					PAGE_SEARCH.getOrDefault(page, ""), standViews);
		}
	}

	/** Above the Client and the Gameplay page's rows: a search by name, key or {@code mod:}, kept per page while the game runs. */
	private void addSearchToolbar(int x, int y) {
		ConfigControls.PaperField field = new ConfigControls.PaperField(font, Component.translatable(TEXT + "search.settings"), ConfigEntry.Kind.STRING);
		field.setHint(Component.translatable(TEXT + "search.hint"));
		field.setValue(PAGE_SEARCH.getOrDefault(page, ""));
		field.place(x + 9, y + 2, windowWidth - 18 - CLEAR_WIDTH - 3, PaperUi.CONTROL_HEIGHT);
		selectKeptSearch(field);
		field.setResponder(text -> {
			if (!text.equals(PAGE_SEARCH.getOrDefault(page, ""))) {
				PAGE_SEARCH.put(page, text);
				if (list != null) {
					list.setScrollAmount(0);
					rebuildRows();
				}
			}
		});
		searchBox = addRenderableWidget(field);
		addClearButton(field, x + windowWidth - 9 - CLEAR_WIDTH, y + 2);
	}

	private void selectKeptSearch(ConfigControls.PaperField field) {
		if (searchShownOn != page) {
			searchShownOn = page;
			field.selectKeptText();
		}
	}

	private static final int CLEAR_WIDTH = 14;

	/** The small button at a search field's end that empties it; only an outline while there is nothing to clear. */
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

	@Override
	public void rowsChanged() {
		if (list != null) {
			rebuildRows();
		}
	}

	// a search found the HUD layout page: it opens as its tab would, with what is typed here sent first
	@Override
	public void openHudLayout() {
		if (list != null) {
			list.sendUnsentEdits();
		}
		JojoMenuTabs.SETTINGS_HUD_LAYOUT.onTabClick(minecraft, this);
	}

	// as leaving does: what is typed here is sent first, and an edit refused now is told before anything else
	@Override
	public void openPage(AddonSettingsPages.Page page) {
		if (list != null) {
			list.sendUnsentEdits();
		}
		if (clientStore != null && readNotice(clientStore, Util.getMillis())) {
			return;
		}
		Screen screen = AddonSettingsPages.open(page, this);
		if (screen != null) {
			// the page may save client settings of its own: they are read again on the way back
			clientStore = null;
			standsStore = null;
			minecraft.setScreen(screen);
		}
	}

	/** Above the Stands: a search by name and a filter by part, both kept while the game runs. */
	private void addStandsToolbar(int x, int y) {
		// a part's name with its icon, "Stardust Crusaders" the longest, fits beside its chevron
		int filterWidth = Math.max(64, Math.min(150, windowWidth * 2 / 5));
		int fieldX = x + 9;
		int fieldWidth = windowWidth - 18 - filterWidth - 4 - CLEAR_WIDTH - 3;
		ConfigControls.PaperField field = new ConfigControls.PaperField(font, Component.translatable(TEXT + "search"), ConfigEntry.Kind.STRING);
		field.setHint(Component.translatable(TEXT + "search.hint"));
		field.setValue(standSearch);
		field.place(fieldX, y + 2, fieldWidth, PaperUi.CONTROL_HEIGHT);
		selectKeptSearch(field);
		field.setResponder(text -> {
			if (!text.equals(standSearch)) {
				standSearch = text;
				if (list != null) {
					list.setScrollAmount(0);
					rebuildRows();
				}
			}
		});
		searchBox = addRenderableWidget(field);
		addClearButton(field, fieldX + fieldWidth + 3, y + 2);
		partButton = addRenderableWidget(new PaperAction(x + windowWidth - 9 - filterWidth, y + 2, filterWidth, PaperUi.CONTROL_HEIGHT,
				partName(standPart), button -> cyclePart(1)) {
			@Override
			protected boolean isValidClickButton(int button) {
				return button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && isMouseOver(mouseX, mouseY) && active && visible) {
					playDownSound(minecraft.getSoundManager());
					cyclePart(-1);
					return true;
				}
				return super.mouseClicked(mouseX, mouseY, button);
			}

			@Override
			protected boolean showsChevron() {
				return true;
			}

			// a part shown by its number has its whole name in the page's own tooltip
			@Override
			public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				super.renderWidget(graphics, mouseX, mouseY, partialTick);
				if (isHovered()) {
					List<Component> lines = new ArrayList<>();
					OptionalText.add(lines, partFullName);
					if (!lines.isEmpty()) {
						showTooltip(lines);
					}
				}
			}
		});
		showPart();
	}

	// the part's whole name when it fits beside the chevron, else "Part 3" with the whole name in its tooltip
	private void showPart() {
		if (partButton == null) {
			return;
		}
		Component full = partName(standPart);
		Component shown = full;
		net.minecraft.resources.ResourceLocation id = standPart == null || standPart.isEmpty() ? null
				: net.minecraft.resources.ResourceLocation.tryParse(standPart);
		if (id != null && font.width(full) > partButton.getWidth() - 14 && id.getPath().matches("p\\d+")) {
			shown = Component.translatable(TEXT + "parts.short", id.getPath().substring(1));
		}
		partButton.setMessage(shown);
		partFullName = shown == full ? null : full;
	}

	private @Nullable Component partFullName;

	// all parts, then each part the Stands are in, the Stands of no part last
	private void cyclePart(int direction) {
		List<String> options = new ArrayList<>();
		options.add(null);
		standViews.parts(ConfigRowList.cardStands(this)).keySet().forEach(part -> options.add(part != null ? part.toString() : ""));
		int index = options.indexOf(standPart);
		standPart = options.get(Math.floorMod((index < 0 ? 0 : index) + direction, options.size()));
		if (list != null) {
			list.setScrollAmount(0);
			rebuildRows();
		}
	}

	private Component partName(@Nullable String part) {
		if (part == null) {
			return Component.translatable(TEXT + "parts.all");
		}
		if (part.isEmpty()) {
			return Component.translatable(TEXT + "parts.none");
		}
		Component name = standViews.parts(ConfigRowList.cardStands(this)).get(net.minecraft.resources.ResourceLocation.tryParse(part));
		return name != null ? name : Component.literal(part);
	}

	private void showPage(Page next) {
		if (next == page) {
			return;
		}
		if (list != null) {
			list.sendUnsentEdits();
			scrollByPage.put(page, list.getScrollAmount());
		}
		list = null;
		page = next;
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
		JojoMenuTabs.onTabOpened(getTab());
		rebuildWidgets();
	}

	// A rebuild (a dialog opened over this screen or closed, an answer that changed the rows) keeps the player's place: the
	// base class would focus the first row for one who last used the keyboard, and that scrolls the list back to its top.
	@Override
	protected void setInitialFocus() {
		if (!focusedOnce) {
			focusedOnce = true;
			super.setInitialFocus();
		}
	}

	@Override
	public void tick() {
		long now = Util.getMillis();
		stepStores(now);
		if (ConfigLook.classic() && !closing && (serverStore == null || !serverStore.busy())) {
			// the look was switched on the Client page: the official screen takes over on the same tab
			minecraft.setScreen(ClassicConfigScreen.of(lastScreen, page));
			return;
		}
		if (list != null) {
			list.tickControls(now);
		}
		if (builtFor != store().access() || builtEntries != store().entries().size()) {
			rebuildWidgets();
		}
		// closing again: an edit made while it waited goes too
		if (closing && (serverStore == null || !serverStore.busy())) {
			onClose();
		}
	}

	/** The stores keep answering while a dialog is on top: the dialog calls this from its own tick. */
	@Override
	public void stepStores(long now) {
		if (serverStore != null) {
			serverStore.tick(now);
			readNotice(serverStore, now);
		}
		if (clientStore != null) {
			clientStore.tick(now);
			readNotice(clientStore, now);
		}
	}

	private boolean readNotice(ConfigStore source, long now) {
		ConfigStore.Notice notice = source.takeNotice();
		if (notice == null) {
			return false;
		}
		boolean error = notice.severity() == ConfigStore.Severity.ERROR;
		if (!error) {
			clearStatus();
		}
		else {
			setStatus(Component.translatable(notice.textKey(), notice.args().toArray()), true);
			closing = false;
			if (notice.flashKey() != null) {
				refusedAt.put(notice.flashKey(), now);
			}
		}
		return error;
	}

	@Override
	public void setStatus(Component text, boolean error) {
		statusText = text;
		statusColor = error ? PaperUi.ERROR : PaperUi.ON;
		statusUntil = Util.getMillis() + (error ? ERROR_NOTICE_MILLIS : OK_NOTICE_MILLIS);
	}

	@Override
	public void clearStatus() {
		statusText = null;
	}

	@Override
	public long refusalAge(String key) {
		Long at = refusedAt.get(key);
		return at == null ? -1 : Util.getMillis() - at;
	}

	@Override
	public void showTooltip(List<Component> lines) {
		tooltipNow = lines;
	}

	@Override
	public HoverTip hoverTip() {
		return hoverTip;
	}

	@Override
	public void openList(ConfigEntry entry) {
		// the entry's own card: an add-on's editor, a colour's palette, a list's tick boxes, or the plain list editor
		minecraft.setScreen(SettingEditorHost.editor(this, storeOf(entry.key()), entry));
	}

	@Override
	public void typedValueRejected(ConfigEntry entry) {
		if (ConfigWidgetRules.isColor(entry)) {
			setStatus(Component.translatable(TEXT + "color.invalid"), true);
			return;
		}
		Component range = ConfigTooltips.rangeOf(entry);
		setStatus(range != null ? range : Component.translatable(TEXT + "status.invalid_value"), true);
	}

	@Override
	public void confirmResetKeys(Component sectionTitle, List<String> keys) {
		List<String> modified = keys.stream().filter(key -> {
			ConfigEntry entry = store().entry(key);
			return entry != null && ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.isModified(entry) && editable(key);
		}).toList();
		ConfigStore target = store();
		minecraft.setScreen(ConfigDiffScreen.ofChanges(this, Component.translatable(TEXT + "reset_section_title", sectionTitle),
				Component.translatable(TEXT + "confirm_reset"), toDefaults(target, modified, false),
				done -> target.resetKeys(modified, done)));
	}

	private void confirmResetAll() {
		ConfigStore target = store();
		Predicate<ConfigEntry> onPage = onPage();
		List<String> modified = resettable(target, onPage);
		List<ConfigDiffScreen.Row> rows = page == Page.STANDS ? toStandDefaults(target, modified) : toDefaults(target, modified, true);
		// rows that came in behind the dialog (the server's answer, another operator's edit) were not shown: only the listed go
		Set<String> shown = Set.copyOf(modified);
		Predicate<ConfigEntry> listed = onPage.and(entry -> shown.contains(entry.key()));
		minecraft.setScreen(ConfigDiffScreen.ofChanges(this, Component.translatable(TEXT + "reset_all_title", pageName(page)),
				Component.translatable(TEXT + "confirm_reset"), rows,
				done -> target.resetAll(resettable(target, onPage).equals(modified) ? onPage : listed, done)));
	}

	private List<String> resettable(ConfigStore target, Predicate<ConfigEntry> onPage) {
		return target.entries().stream()
				.filter(entry -> onPage.test(entry) && ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.isModified(entry) && editable(entry.key()))
				.map(ConfigEntry::key).toList();
	}

	/** Each Stand's rows, its add-on's after them, under the Stand's name: a row's own name says nothing of whose it is. */
	private List<ConfigDiffScreen.Row> toStandDefaults(ConfigStore source, List<String> keys) {
		Set<String> wanted = new HashSet<>(keys);
		List<ConfigWidgetRules.StandBlock> blocks = new ArrayList<>(ConfigWidgetRules.standBlocks(source.entries(), stands()));
		blocks.sort(java.util.Comparator.comparing(block -> standViews.view(block.standId()), StandViews.ORDER));
		List<ConfigDiffScreen.Row> rows = new ArrayList<>();
		Set<String> listed = new HashSet<>();
		for (ConfigWidgetRules.StandBlock block : blocks) {
			List<String> own = block.keys().stream().filter(key -> wanted.contains(key) && listed.add(key)).toList();
			if (own.isEmpty()) {
				continue;
			}
			rows.add(ConfigDiffScreen.Row.heading(standViews.view(block.standId()).name()));
			for (String key : own) {
				ConfigEntry entry = source.entry(key);
				rows.add(ConfigDiffScreen.Row.of(entry, entry.value(), entry.defaultValue(), entry.restart()));
			}
		}
		return rows;
	}

	@Override
	public void confirmPreset(CoreConfigPresets.Preset preset) {
		minecraft.setScreen(ConfigDiffScreen.ofPreset(this, serverStore(), preset));
	}

	@Override
	public void confirmPresetDefaults() {
		ConfigEditSession session = serverStore();
		Set<String> keys = new LinkedHashSet<>();
		List<CoreConfigPresets.Preset> presets = CoreConfigPresets.entries();
		presets.forEach(preset -> keys.addAll(preset.values().keySet()));
		List<String> modified = keys.stream().filter(key -> {
			ConfigEntry entry = session.entry(key);
			return entry != null && ConfigWidgetRules.isModified(entry);
		}).toList();
		minecraft.setScreen(ConfigDiffScreen.ofChanges(this, Component.translatable("jojo_ripples.config.preset.defaults_title"),
				Component.translatable(TEXT + "confirm_reset"), toDefaults(session, modified, false), done -> {
					for (int i = 0; i < presets.size(); i++) {
						session.resetPreset(presets.get(i).id(), i == presets.size() - 1 ? done : null);
					}
				}));
	}

	/** With {@code named}, each add-on's rows come under its name: a row's own name says nothing of whose it is. */
	private static List<ConfigDiffScreen.Row> toDefaults(ConfigStore source, List<String> keys, boolean named) {
		List<ConfigDiffScreen.Row> rows = new ArrayList<>();
		for (String key : keys) {
			ConfigEntry entry = source.entry(key);
			if (entry != null && !(named && ConfigWidgetRules.isAddon(entry))) {
				JsonElement after = ClientConfigEditor.afterReset(entry, keys);
				if (!after.equals(entry.value())) {
					rows.add(ConfigDiffScreen.Row.of(entry, entry.value(), after, entry.restart()));
				}
			}
		}
		if (named) {
			List<ConfigEntry> addons = keys.stream().map(source::entry).filter(entry -> entry != null && ConfigWidgetRules.isAddon(entry)).toList();
			for (ConfigWidgetRules.Block block : ConfigWidgetRules.blocks(addons, PaperUi::blockName)) {
				rows.add(ConfigDiffScreen.Row.heading(Component.literal(PaperUi.blockName(block.modId()))));
				block.keys().forEach(key -> {
					ConfigEntry entry = source.entry(key);
					rows.add(ConfigDiffScreen.Row.of(entry, entry.value(), entry.defaultValue(), entry.restart()));
				});
			}
		}
		return rows;
	}

	private static Component pageName(Page page) {
		return Component.translatable(TEXT + pageKey(page));
	}

	private static String pageKey(Page page) {
		return switch (page) {
			case CLIENT -> "page.client";
			case GAMEPLAY -> "page.gameplay";
			case STANDS -> "page.stands";
		};
	}

	@Override
	public void onClose() {
		if (list != null) {
			list.sendUnsentEdits();
		}
		// an edit refused on its way out (a client file that cannot be saved) is told now and keeps the screen open
		long now = Util.getMillis();
		boolean refused = serverStore != null && readNotice(serverStore, now);
		if (clientStore != null && readNotice(clientStore, now) || refused) {
			return;
		}
		// the server's edits go one request at a time, and only while this screen ticks its store, whichever page they were
		// made on: it waits for the last answer, as long as answers come (a request with none ends the wait with its notice)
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

	@Override
	public void removed() {
		if (list != null) {
			list.sendUnsentEdits();
		}
		// a Resolve music preview is this screen's: it ends with it, and the game's music comes back
		ResolveBgmPreview.stop();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && list != null && list.dropFocusedEdit()) {
			return true;
		}
		if (list != null && list.pageKey(keyCode, getFocused())) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			IJojoMenuTab tab = getTabAt(mouseX, mouseY, this);
			if (tab == JojoMenuTabs.SETTINGS_CLIENT) {
				showPage(Page.CLIENT);
				return true;
			}
			if (tab == JojoMenuTabs.SETTINGS_GAMEPLAY) {
				showPage(Page.GAMEPLAY);
				return true;
			}
			if (tab == JojoMenuTabs.SETTINGS_STANDS) {
				showPage(Page.STANDS);
				return true;
			}
			if (tab == JojoMenuTabs.CATEGORY_SETTINGS) {
				return true;
			}
		}
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		hoverTip.cancel();
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		hoverTip.cancel();
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean isPauseScreen() {
		return lastScreen != null;
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.blitSprite(PaperUi.WINDOW, getWindowX(this), getWindowY(this), windowWidth, windowHeight);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean noAnswer = store().access() == Access.NO_ANSWER;
		retry.visible = noAnswer;
		resetAll.visible = !noAnswer && !store().entries().isEmpty();
		Predicate<ConfigEntry> onPage = onPage();
		resetAll.active = store().entries().stream().anyMatch(entry -> onPage.test(entry) && ConfigWidgetRules.isShown(entry)
				&& ConfigWidgetRules.isModified(entry) && editable(entry.key()));
		tooltipNow = null;
		super.render(graphics, mouseX, mouseY, partialTick);
		renderHeader(graphics);
		renderBand(graphics);
		renderEmptyMessage(graphics);
		renderStatus(graphics);
		renderTabs(graphics, this);
		renderTooltips();
		renderTabTooltip(graphics, this, mouseX, mouseY);
		hoverTip.render(graphics, font, mouseX, mouseY);
	}

	private void renderHeader(GuiGraphics graphics) {
		int x = getWindowX(this);
		int y = getWindowY(this);
		Component name = pageName(page).copy().withStyle(net.minecraft.ChatFormatting.BOLD);
		PaperUi.text(graphics, font, name, x + (windowWidth - font.width(name)) / 2, y + 7, PaperUi.INK);
		int lineY = y + headerHeight() - 2;
		graphics.fill(x + 8, lineY, x + windowWidth - 8, lineY + 1, PaperUi.LINE_SOFT);
		int footerY = y + windowHeight - FOOTER;
		graphics.fill(x + 8, footerY, x + windowWidth - 8, footerY + 1, PaperUi.LINE_SOFT);
	}

	private void renderBand(GuiGraphics graphics) {
		Component band = bandMessage();
		if (band == null) {
			return;
		}
		int x = getWindowX(this) + 8;
		int y = getWindowY(this) + headerHeight() - 1;
		List<FormattedCharSequence> lines = PaperUi.fit(font, band.getString(), windowWidth - 36, 2);
		int height = bandHeight() - 1;
		graphics.fill(x, y, x + windowWidth - 16, y + height, PaperUi.PANEL);
		Access access = store().access();
		Glyph glyph = access == Access.READ_ONLY || access == Access.NO_WORLD ? Glyph.LOCK : Glyph.SYNC;
		PaperUi.glyph(graphics, glyph, x + 4, y + (height - 9) / 2, PaperUi.INK_SOFT);
		int textY = y + (height - lines.size() * 10 + 2) / 2;
		for (FormattedCharSequence line : lines) {
			PaperUi.text(graphics, font, line, x + 16, textY, PaperUi.INK);
			textY += 10;
		}
	}

	private void renderEmptyMessage(GuiGraphics graphics) {
		if (!store().entries().isEmpty()) {
			return;
		}
		List<FormattedCharSequence> lines = PaperUi.fit(font, Component.translatable(TEXT + emptyKey()).getString(), windowWidth - 40, 3);
		int y = getWindowY(this) + windowHeight / 2 - lines.size() * 5;
		for (FormattedCharSequence line : lines) {
			PaperUi.text(graphics, font, line, getWindowX(this) + (windowWidth - font.width(line)) / 2, y, PaperUi.INK_SOFT);
			y += 10;
		}
	}

	private void renderStatus(GuiGraphics graphics) {
		int x = getWindowX(this);
		int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
		int left = x + 9 + (resetAll.visible ? resetAll.getWidth() : retry.visible ? retry.getWidth() : 0) + 6;
		int right = x + windowWidth - 9 - doneWidth - 6;
		int y = getWindowY(this) + windowHeight - FOOTER + 10;
		Component text;
		int color;
		if (store().busy()) {
			text = Component.translatable(TEXT + "status.waiting");
			color = PaperUi.PENDING;
		}
		else if (statusText != null && Util.getMillis() < statusUntil) {
			text = statusText;
			color = statusColor;
		}
		else {
			return;
		}
		String full = text.getString();
		String shown = PaperUi.oneLine(font, full, right - left);
		PaperUi.text(graphics, font, Component.literal(shown), left + (right - left - font.width(shown)) / 2, y, color);
	}

	// a reset's or a part's words at once; a row reached with the keyboard has its whole text beside it. The rows'
	// own text under the pointer is the hover box's.
	private void renderTooltips() {
		if (tooltipNow != null) {
			setPaperTooltip(tooltipNow, null);
			return;
		}
		if (list == null) {
			return;
		}
		// the list's focus stays on a row while the search box has the screen's, and a search's new rows leave it on none of them
		if (minecraft.getLastInputType().isKeyboard() && getFocused() == list && list.getFocused() != null
				&& list.children().contains(list.getFocused())) {
			AbstractWidget widget = list.getFocused().focusedWidget();
			List<Component> lines = list.getFocused().tooltip();
			if (!lines.isEmpty() && widget != null) {
				setPaperTooltip(lines, widget.getRectangle());
			}
		}
	}

	private void setPaperTooltip(List<Component> lines, @Nullable ScreenRectangle beside) {
		int wrap = Math.min(230, Math.max(120, width - 40));
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		for (int i = 0; i < lines.size(); i++) {
			int color = i == 0 ? PaperUi.INK : PaperUi.INK_SOFT;
			wrapped.addAll(CjkText.split(font, lines.get(i).copy().withColor(color & 0xFFFFFF), wrap));
		}
		setTooltipForNextRenderPass(wrapped, beside != null ? new BelowOrAboveWidgetTooltipPositioner(beside)
				: DefaultTooltipPositioner.INSTANCE, true);
		TooltipParams.set(TooltipParams.paperStyle(1));
	}

	/** Used by the dialogs: draws this screen behind them, its own controls out of reach. */
	@Override
	public void renderBehindDialog(GuiGraphics graphics, float partialTick) {
		render(graphics, -1, -1, partialTick);
	}
}
