package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.core.api.client.AddonSettingsPages;
import rotp.core.client.sound.resolvebgm.ResolveBgmChoice;
import rotp.core.client.sound.resolvebgm.ResolveBgmPreview;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.ClientModSettingsScreen;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.client.screen.ConfigControls.Control;
import rotp.core.config.client.screen.ConfigControls.GlyphButton;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.config.client.screen.PaperUi.Glyph;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.CoreConfigPresets;
import rotp.core.config.editor.client.AddonPageRules;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.config.editor.client.ConfigWidgetRules.Block;
import rotp.core.config.editor.client.ConfigWidgetRules.Group;
import rotp.core.config.editor.client.ConfigWidgetRules.Section;
import rotp.core.config.editor.client.ConfigWidgetRules.StandBlock;
import rotp.core.config.editor.client.StandConfigBindings;
import rotp.core.config.editor.StandConfigCatalog;

/** The rows of one settings tab. Rows hold keys, not values: each frame they read what the store has accepted. */
public final class ConfigRowList extends PaperList<ConfigRowList.Row> {
	private static final int REFUSAL_FLASH_MILLIS = 1400;

	private final ConfigScreenHost host;
	// an open add-on block scrolled past its header keeps the header on top, with the group in view
	private @Nullable SectionRow pinned;
	private @Nullable String pinnedGroup;
	private int pinnedTop;
	private int mouseYNow;

	public ConfigRowList(Minecraft minecraft, ConfigScreenHost host, int x, int y, int width, int height) {
		super(minecraft, x, y, width, height, PaperUi.ROW_HEIGHT);
		this.host = host;
	}

	// vanilla keeps the focus on a row it has taken out: that row would still take the keys and draw its hint
	@Override
	protected void replaceEntries(Collection<Row> rows) {
		super.replaceEntries(rows);
		if (getFocused() != null && !children().contains(getFocused())) {
			setFocused(null);
		}
	}

	/** @deprecated kept for callers built against it; use the overload with the search and the Stands' views. */
	@Deprecated
	public void rebuild(ConfigEntry.Side side, Set<String> collapsed, Set<String> openBlocks) {
		rebuild(side, collapsed, openBlocks, "", new StandViews());
	}

	/** @deprecated kept for callers built against it; use the overload with the Stands' views. */
	@Deprecated
	public void rebuild(ConfigEntry.Side side, Set<String> collapsed, Set<String> openBlocks, String search) {
		rebuild(side, collapsed, openBlocks, search, new StandViews());
	}

	/**
	 * The Client or the Gameplay page. A search ({@link SearchQuery}: the row's name or key, {@code mod:} for its mod) shows
	 * only the rows it finds, under their sections and add-on blocks whatever their fold, and leaves out the presets; an
	 * add-on whose name or id the search finds shows all its rows. It also finds the HUD layout page, and this page's rows
	 * that live on Stands' cards, under each Stand's name.
	 */
	public void rebuild(ConfigEntry.Side side, Set<String> collapsed, Set<String> openBlocks, String search, StandViews views) {
		double scroll = getScrollAmount();
		ConfigStore store = host.store();
		SearchQuery query = SearchQuery.parse(search);
		boolean searching = !query.isEmpty();
		// while searching every fold shows what it found; the folds themselves stay as they were
		Set<String> folds = searching ? new HashSet<>() : collapsed;
		List<Row> rows = new ArrayList<>();
		Component hudLayout = Component.translatable("jojo_ripples.hud_layout.title");
		if (ConfigWidgetRules.findsHudLayout(search, hudLayout.getString())) {
			rows.add(new LinkRow(host, hudLayout, host::openHudLayout));
		}
		if (side == ConfigEntry.Side.SERVER && !store.entries().isEmpty() && !searching) {
			rows.add(new SectionRow(host, "presets", List.of(), collapsed));
			if (!collapsed.contains("presets")) {
				rows.add(new PresetRow(host));
			}
		}
		StandConfigBindings.Stands stands = host.stands();
		for (Section section : ConfigWidgetRules.sections(side, store.entries(), stands)) {
			List<ConfigEntry> found = section.entries().stream().filter(entry -> matches(query, entry, null)).toList();
			if (found.isEmpty()) {
				continue;
			}
			List<String> keys = section.entries().stream().map(ConfigEntry::key).toList();
			rows.add(new SectionRow(host, section.id(), keys, folds));
			if (folds.contains(section.id())) {
				continue;
			}
			ConfigWidgetRules.Drawer drawer = ConfigWidgetRules.drawer(section.id(), found);
			String scope = side + "/" + section.id();
			addSectionRows(rows, scope, drawer.main(), folds, searching);
			if (!drawer.advanced().isEmpty()) {
				String id = ConfigWidgetRules.drawerId(section.id());
				boolean open = !folds.contains(id);
				rows.add(new GroupRow(host, Component.translatableWithFallback(ADVANCED, "Advanced").getString(),
						drawer.advanced().stream().map(ConfigEntry::key).toList(), open, () -> flip(folds, id)));
				if (open) {
					if (!searching && section.id().equals(ConfigWidgetRules.STAND_AURA_SECTION)) {
						rows.add(new StandAuraLookRow(host));
					}
					addSectionRows(rows, scope, drawer.advanced(), folds, searching);
				}
			}
		}
		// a Stand's rows are on its card on the Stands page, and rows a rule gives a section are in it
		List<AddonSettingsPages.Page> pages = pages(host, side).stream()
				.filter(page -> StandConfigBindings.cardOf(page.id().getNamespace(), side, stands) == null).toList();
		List<Block> blocks = AddonPageRules.blocks(ConfigWidgetRules.blocks(store.entries().stream()
				.filter(entry -> ConfigWidgetRules.inAddonBlock(entry, stands)).toList(), PaperUi::blockName),
				pages.stream().map(page -> page.id().getNamespace()).toList(), PaperUi::blockName);
		boolean divided = false;
		for (Block block : blocks) {
			String blockName = PaperUi.blockName(block.modId());
			boolean wholeBlock = !searching || query.matches(List.of(blockName, block.modId()), List.of(block.modId(), blockName));
			List<AddonSettingsPages.Page> blockPages = pages.stream().filter(page -> page.id().getNamespace().equals(block.modId())
					&& (wholeBlock || matches(query, page))).toList();
			List<Group> groups = block.groups().stream()
					.map(group -> new Group(group.path(), group.entries().stream()
							.filter(entry -> wholeBlock || matches(query, entry, blockName)).toList()))
					.filter(group -> !group.entries().isEmpty()).toList();
			if (groups.isEmpty() && blockPages.isEmpty()) {
				continue;
			}
			if (!divided) {
				rows.add(new DividerRow(host, Component.translatableWithFallback("jojo_ripples.config.screen.addons", "Add-ons")));
				divided = true;
			}
			// the same add-on's two pages have different owners, and each keeps its own fold
			String id = side + "/" + block.modId();
			rows.add(new SectionRow(host, Component.literal(blockName), block.keys(),
					() -> searching || openBlocks.contains(id), () -> {
						if (!searching && !openBlocks.remove(id)) {
							openBlocks.add(id);
						}
					}, id));
			if (searching || openBlocks.contains(id)) {
				// above the settings: under them it would read as one of the last group's
				blockPages.forEach(page -> rows.add(new PageRow(host, page)));
				int headed = 0;
				int total = block.keys().size();
				for (Group group : groups) {
					if (block.groups().size() > 1 && !group.path().isEmpty()) {
						String fold = FLIP + id + "/" + group.path();
						boolean open = searching || ConfigWidgetRules.groupStartsFolded(headed++, total) == openBlocks.contains(fold);
						// a search shows every group open, and leaves the folds as they were
						rows.add(new GroupRow(host, PaperUi.groupName(block.modId(), group.path()), keys(group), open, () -> {
							if (!searching) {
								flip(openBlocks, fold);
							}
						}));
						if (!open) {
							continue;
						}
					}
					group.entries().forEach(entry -> rows.add(new SettingRow(host, entry)));
				}
			}
		}
		if (searching) {
			addCardFinds(rows, side, query, openBlocks, views);
		}
		if (searching && rows.isEmpty()) {
			rows.add(new MessageRow(host, Component.translatable("jojo_ripples.config.screen.checklist.no_match")));
		}
		replaceEntries(rows);
		setScrollAmount(scroll);
	}

	// the rows of this page's store that live on Stands' cards, which a search here still finds: under each Stand's name, after
	// a line naming the Stands page they are on
	private void addCardFinds(List<Row> rows, ConfigEntry.Side side, SearchQuery query, Set<String> openBlocks, StandViews views) {
		java.util.Comparator<ResourceLocation> order = java.util.Comparator.comparing(views::view, StandViews.ORDER);
		java.util.function.Predicate<ResourceLocation> standFound =
				stand -> query.matchesId(views.view(stand).name().getString(), stand.toString(), null);
		StandConfigBindings.Stands stands = host.stands();
		Map<ResourceLocation, List<AddonSettingsPages.Page>> pages = new HashMap<>();
		for (AddonSettingsPages.Page page : pages(host, side)) {
			ResourceLocation stand = StandConfigBindings.cardOf(page.id().getNamespace(), side, stands);
			if (stand != null && (standFound.test(stand) || matches(query, page))) {
				pages.computeIfAbsent(stand, id -> new ArrayList<>()).add(page);
			}
		}
		List<ConfigWidgetRules.CardFind> finds = new ArrayList<>(ConfigWidgetRules.cardFinds(host.store().entries(), stands, order,
				entry -> matches(query, entry, null), standFound));
		pages.keySet().stream().filter(stand -> finds.stream().noneMatch(find -> find.standId().equals(stand))).toList()
				.forEach(stand -> finds.add(new ConfigWidgetRules.CardFind(stand, List.of())));
		if (finds.isEmpty()) {
			return;
		}
		finds.sort(java.util.Comparator.comparing(ConfigWidgetRules.CardFind::standId, order));
		rows.add(new DividerRow(host, Component.translatable("jojo_ripples.config.screen.page.stands")));
		for (ConfigWidgetRules.CardFind find : finds) {
			StandViews.View view = views.view(find.standId());
			String id = "FIND/" + side + "/" + find.standId();
			String fold = FLIP + id;
			List<String> keys = find.entries().stream().map(ConfigEntry::key).toList();
			rows.add(new SectionRow(host, view.name(), keys, () -> !openBlocks.contains(fold), () -> flip(openBlocks, fold), id).withStand(view));
			if (!openBlocks.contains(fold)) {
				find.entries().forEach(entry -> rows.add(new SettingRow(host, entry)));
				pages.getOrDefault(find.standId(), List.of()).forEach(page -> rows.add(new PageRow(host, page)));
			}
		}
	}

	/**
	 * A section made of one add-on's groups (Spin's, the Saint's Corpse's) names each group, as that add-on's block would,
	 * and folds them as it would. {@code folds} keeps, past the section's own folds, the groups turned from how they start.
	 */
	private void addSectionRows(List<Row> rows, String scope, List<ConfigEntry> found, Set<String> folds, boolean searching) {
		if (found.isEmpty()) {
			return;
		}
		String mod = found.stream().allMatch(ConfigWidgetRules::isAddon)
				&& found.stream().map(entry -> AddonConfigKeys.modId(entry.key())).distinct().count() == 1
				? AddonConfigKeys.modId(found.getFirst().key()) : null;
		List<Group> groups = mod == null ? List.of() : ConfigWidgetRules.blocks(found, id -> id).getFirst().groups();
		if (groups.size() < 2) {
			found.forEach(entry -> addSetting(rows, entry));
			return;
		}
		int headed = 0;
		for (Group group : groups) {
			if (!group.path().isEmpty()) {
				String fold = FLIP + scope + "/" + group.path();
				boolean open = searching || ConfigWidgetRules.groupStartsFolded(headed++, found.size()) == folds.contains(fold);
				rows.add(new GroupRow(host, PaperUi.groupName(mod, group.path()), keys(group), open, () -> {
					if (!searching) {
						flip(folds, fold);
					}
				}));
				if (!open) {
					continue;
				}
			}
			group.entries().forEach(entry -> rows.add(new SettingRow(host, entry)));
		}
	}

	// a setting's row; under the Resolve music's, its folder and its preview
	private void addSetting(List<Row> rows, ConfigEntry entry) {
		rows.add(new SettingRow(host, entry));
		if (ConfigWidgetRules.isResolveBgm(entry)) {
			rows.add(new ResolveBgmRow(host));
		}
	}

	// a fold kept as a turn from how the group starts, beside the sections' and blocks' own
	private static final String FLIP = "flip:";
	private static final String ADVANCED = "jojo_ripples.config.screen.advanced";

	private static void flip(Set<String> folds, String id) {
		if (!folds.remove(id)) {
			folds.add(id);
		}
	}

	private static List<String> keys(Group group) {
		return group.entries().stream().map(ConfigEntry::key).toList();
	}

	/** Whether the search finds a setting: by its name, its key, or {@code mod:} its mod (the core's for a core setting). */
	private static boolean matches(SearchQuery query, ConfigEntry entry, @Nullable String blockName) {
		if (query.isEmpty()) {
			return true;
		}
		String mod = ConfigWidgetRules.isAddon(entry) ? AddonConfigKeys.modId(entry.key()) : rotp.core.core.JojoMod.MOD_ID;
		List<String> modTexts = new ArrayList<>(List.of(mod, SearchQuery.modName(mod)));
		if (blockName != null) {
			modTexts.add(blockName);
		}
		return query.matches(List.of(PaperUi.label(entry).getString(), entry.key()), modTexts);
	}

	/** The add-ons' own pages of a side; a world's only while a world's settings are there. */
	private static List<AddonSettingsPages.Page> pages(ConfigScreenHost host, ConfigEntry.Side side) {
		boolean there = side == ConfigEntry.Side.CLIENT
				|| host.store().entries().stream().anyMatch(entry -> entry.side() == ConfigEntry.Side.SERVER);
		return there ? AddonSettingsPages.pages(side) : List.of();
	}

	private static boolean matches(SearchQuery query, AddonSettingsPages.Page page) {
		String mod = page.id().getNamespace();
		return query.matches(List.of(page.name().getString(), page.id().toString()), List.of(mod, SearchQuery.modName(mod), PaperUi.blockName(mod)));
	}

	/** The pages on the Stands' cards, both sides'. */
	private static Map<ResourceLocation, List<AddonSettingsPages.Page>> cardPages(ConfigScreenHost host) {
		StandConfigBindings.Stands stands = host.stands();
		Map<ResourceLocation, List<AddonSettingsPages.Page>> byStand = new HashMap<>();
		for (ConfigEntry.Side side : ConfigEntry.Side.values()) {
			for (AddonSettingsPages.Page page : pages(host, side)) {
				ResourceLocation stand = StandConfigBindings.cardOf(page.id().getNamespace(), side, stands);
				if (stand != null) {
					byStand.computeIfAbsent(stand, id -> new ArrayList<>()).add(page);
				}
			}
		}
		return byStand;
	}

	/** The Stands with a card on the Stands page. */
	static List<ResourceLocation> cardStands(ConfigScreenHost host) {
		return AddonPageRules.cards(ConfigWidgetRules.standBlocks(host.store().entries(), host.stands()), cardPages(host).keySet()).stream()
				.map(StandBlock::standId).toList();
	}

	/**
	 * The Stands page: one folded block per Stand the search and the part filter leave, by part and name, each with its own
	 * groups and then its add-on's settings. The blocks keep the add-on blocks' fold, pinned header and reset. A search
	 * that finds a Stand shows its whole block; one that finds only some of its rows shows those, open.
	 */
	public void rebuildStands(Set<String> openBlocks, StandViews views, String search, @Nullable String partFilter) {
		double scroll = getScrollAmount();
		List<Row> rows = new ArrayList<>();
		Map<ResourceLocation, List<AddonSettingsPages.Page>> cardPages = cardPages(host);
		List<StandBlock> blocks = new ArrayList<>(AddonPageRules.cards(
				ConfigWidgetRules.standBlocks(host.store().entries(), host.stands()), cardPages.keySet()));
		blocks.sort(java.util.Comparator.comparing(block -> views.view(block.standId()), StandViews.ORDER));
		SearchQuery query = SearchQuery.parse(search);
		java.util.function.Predicate<ConfigEntry> rowFound = entry -> !query.isEmpty() && matches(query, entry, null);
		for (StandBlock block : blocks) {
			StandViews.View view = views.view(block.standId());
			if (!StandViews.inPart(view, partFilter)) {
				continue;
			}
			boolean standFound = ConfigWidgetRules.matchesSearch(search, view.name().getString(), block.standId(), addonName(block));
			List<AddonSettingsPages.Page> pages = cardPages.getOrDefault(block.standId(), List.of()).stream()
					.filter(page -> standFound || matches(query, page)).toList();
			List<Group> groups = AddonPageRules.cardGroups(ConfigWidgetRules.foundGroups(block.groups(), standFound, rowFound),
					pages.stream().anyMatch(page -> page.side() == ConfigEntry.Side.CLIENT),
					pages.stream().anyMatch(page -> page.side() == ConfigEntry.Side.SERVER));
			List<Group> shared = block.shared() == null ? List.of() : ConfigWidgetRules.foundGroups(block.shared().groups(), standFound, rowFound);
			if (groups.isEmpty() && shared.isEmpty()) {
				continue;
			}
			String id = "STANDS/" + block.standId();
			// a card the search opened for its rows folds the other way round, and its fold is its own
			String fold = standFound ? id : FLIP + "FOUND/" + id;
			BooleanSupplier open = () -> standFound == openBlocks.contains(fold);
			List<String> keys = new ArrayList<>();
			groups.forEach(group -> keys.addAll(keys(group)));
			shared.forEach(group -> keys.addAll(keys(group)));
			rows.add(new SectionRow(host, view.name(), keys, open, () -> flip(openBlocks, fold), id).withStand(view));
			if (!open.getAsBoolean()) {
				continue;
			}
			// the card's own groups stay open; its add-ons' many fold past the first on a long card. A card opened for its rows
			// opens them all, and keeps its groups' folds apart from the browsing ones as it keeps its own
			String groupScope = standFound ? id : "FOUND/" + id;
			int headed = 0;
			int total = keys.size();
			for (Group group : groups) {
				if (ConfigWidgetRules.groupModId(group.path()) == null) {
					rows.add(new GroupRow(host, cardGroupName(group.path())));
				}
				else if (!addFoldingGroup(rows, openBlocks, groupScope + "/" + group.path(), cardGroupName(group.path()), group,
						standFound && ConfigWidgetRules.groupStartsFolded(headed++, total))) {
					continue;
				}
				group.entries().forEach(entry -> rows.add(new SettingRow(host, entry)));
				ConfigEntry.Side pageSide = group.path().equals(StandConfigBindings.CLIENT_DISPLAY) ? ConfigEntry.Side.CLIENT
						: group.path().equals(StandConfigBindings.SPECIAL) ? ConfigEntry.Side.SERVER : null;
				pages.stream().filter(page -> page.side() == pageSide).forEach(page -> rows.add(new PageRow(host, page)));
			}
			if (!shared.isEmpty()) {
				String heading = Component.translatable(StandConfigCatalog.TEXT + "group.addon_shared", block.sharedBy()).getString();
				for (Group group : shared) {
					String name = group.path().isEmpty() ? heading : heading + " / " + PaperUi.groupName(block.shared().modId(), group.path());
					if (addFoldingGroup(rows, openBlocks, groupScope + "/shared/" + group.path(), name, group,
							standFound && ConfigWidgetRules.groupStartsFolded(headed++, total))) {
						group.entries().forEach(entry -> rows.add(new SettingRow(host, entry)));
					}
				}
			}
		}
		if (rows.isEmpty() && !blocks.isEmpty()) {
			rows.add(new MessageRow(host, Component.translatable(StandConfigCatalog.TEXT + "no_match")));
		}
		replaceEntries(rows);
		setScrollAmount(scroll);
	}

	// a card's group that folds; whether it is open
	private boolean addFoldingGroup(List<Row> rows, Set<String> openBlocks, String id, String name, Group group, boolean startsFolded) {
		String fold = FLIP + id;
		boolean open = startsFolded == openBlocks.contains(fold);
		rows.add(new GroupRow(host, name, keys(group), open, () -> flip(openBlocks, fold)));
		return open;
	}

	// the name of the add-on a card's settings come from, which a search finds the Stand by: the Stand's own, else the first
	// whose rules joined it (The Grateful Dead's, under the Next Album id); the core's interplay file names no add-on
	private static @Nullable String addonName(StandBlock block) {
		List<String> mods = block.keys().stream().filter(AddonConfigKeys::isAddonKey).map(AddonConfigKeys::modId)
				.filter(mod -> !mod.equals(rotp.core.core.JojoMod.MOD_ID)).distinct().toList();
		String own = block.standId().getNamespace();
		return mods.isEmpty() ? null : PaperUi.blockName(mods.contains(own) ? own : mods.getFirst());
	}

	/** A card's group: one the page names, or one of the add-on's own by its own text. */
	static String cardGroupName(String group) {
		String mod = ConfigWidgetRules.groupModId(group);
		return mod != null ? PaperUi.groupName(mod, ConfigWidgetRules.groupPathInMod(group))
				: Component.translatableWithFallback(StandConfigCatalog.TEXT + "group." + group, ConfigWidgetRules.fallbackName(group)).getString();
	}

	public void tickControls(long now) {
		for (Row row : children()) {
			row.tickRow(now);
		}
	}

	/** Sends what is typed or dragged. True when something was. */
	public boolean sendUnsentEdits() {
		boolean any = false;
		for (Row row : children()) {
			any |= row.sendUnsent();
		}
		return any;
	}

	/** Esc: forgets the edit in hand, if there is one, before the screen would close. */
	public boolean dropFocusedEdit() {
		Row focused = getFocused();
		return focused != null && focused.dropUnsent();
	}

	public @Nullable Row hoveredRow() {
		return pinnedCovers(mouseYNow) ? null : getHovered();
	}

	@Override
	public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		mouseYNow = mouseY;
		super.renderWidget(graphics, mouseX, mouseY, partialTick);
		findPinned();
		if (pinned != null) {
			renderPinned(graphics, mouseX, mouseY);
		}
		Row hovered = hoveredRow();
		if (hovered != null && mouseX < getScrollbarPosition()) {
			hovered.offerHoverTip(host.hoverTip(), mouseX, mouseY, getY(), getBottom());
		}
	}

	private void findPinned() {
		pinned = null;
		pinnedGroup = null;
		List<Row> rows = children();
		int first = -1;
		for (int i = 0; i < rows.size(); i++) {
			if (getRowTop(i) + itemHeight > getY()) {
				first = i;
				break;
			}
		}
		if (first < 0) {
			return;
		}
		int header = -1;
		for (int i = first; i >= 0; i--) {
			if (rows.get(i) instanceof SectionRow section) {
				if (section.blockId == null || !section.open.getAsBoolean() || getRowTop(i) >= getY() - 1) {
					return;
				}
				pinned = section;
				header = i;
				break;
			}
		}
		if (pinned == null) {
			return;
		}
		// the group named is the one of the first row the strip leaves mostly in sight; a heading in sight names itself
		int under = first;
		while (under + 1 < rows.size() && getRowTop(under) + itemHeight / 2 < getY() + itemHeight) {
			under++;
		}
		for (int i = under - 1; i > header; i--) {
			if (rows.get(i) instanceof GroupRow group) {
				pinnedGroup = group.name;
				break;
			}
		}
		if (rows.get(under) instanceof GroupRow) {
			pinnedGroup = null;
		}
		// the next header pushes this one out rather than sliding under it
		pinnedTop = getY();
		for (int i = first + 1; i < rows.size(); i++) {
			if (rows.get(i) instanceof SectionRow) {
				pinnedTop = Math.min(getY(), getRowTop(i) - 1 - itemHeight);
				break;
			}
			if (getRowTop(i) > getY() + itemHeight * 2) {
				break;
			}
		}
	}

	private boolean pinnedCovers(double mouseY) {
		return pinned != null && mouseY >= getY() && mouseY < pinnedTop + itemHeight;
	}

	private void renderPinned(GuiGraphics graphics, int mouseX, int mouseY) {
		Font font = host.font();
		int left = getRowLeft() - 2;
		int right = getRowLeft() + getRowWidth() - 2;
		int top = pinnedTop;
		int bottom = top + itemHeight;
		graphics.enableScissor(getX(), getY(), getRight(), getBottom());
		graphics.fill(getX(), top, getScrollbarPosition(), bottom, PaperUi.PAPER);
		boolean hot = mouseX >= left && mouseX < right && mouseY >= Math.max(top, getY()) && mouseY < bottom;
		if (hot) {
			graphics.fill(left, top, right, bottom, PaperUi.HOVER);
		}
		PaperUi.glyph(graphics, Glyph.CHEVRON_DOWN, left + 3, top + 8, PaperUi.INK_SOFT);
		int textX = left + 15 + PaperUi.standIcon(graphics, pinned.stand, left + 14, top + 4);
		String title = PaperUi.oneLine(font, pinned.header.getMessage().getString(), right - textX - 25);
		Component shown = Component.literal(title).withStyle(net.minecraft.ChatFormatting.BOLD);
		PaperUi.text(graphics, font, shown, textX, top + 9, PaperUi.INK);
		int x = textX + font.width(shown);
		if (pinnedGroup != null) {
			String group = PaperUi.oneLine(font, "  ·  " + pinnedGroup, right - 18 - x);
			PaperUi.text(graphics, font, Component.literal(group), x, top + 9, PaperUi.INK_SOFT);
		}
		graphics.fill(left, bottom - 1, right, bottom, PaperUi.LINE_SOFT);
		graphics.fillGradient(getX(), bottom, getScrollbarPosition(), bottom + 4, 0x18000000, 0x00000000);
		graphics.disableScissor();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (pinnedCovers(mouseY) && isMouseOver(mouseX, mouseY) && mouseX < getScrollbarPosition()) {
			if (button == 0) {
				// folding from the pinned header leaves the folded block's header where the pinned one was
				String id = pinned.blockId;
				pinned.header.onPress();
				for (int i = 0; i < children().size(); i++) {
					if (children().get(i) instanceof SectionRow section && id.equals(section.blockId)) {
						setScrollAmount(getScrollAmount() + getRowTop(i) - getY());
						break;
					}
				}
				minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
						net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
			}
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	public @Nullable Row rowAt(double mouseX, double mouseY) {
		return isMouseOver(mouseX, mouseY) ? getEntryAtPosition(mouseX, mouseY) : null;
	}

	public int topOf(Row row) {
		return getRowTop(children().indexOf(row));
	}

	public abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
		void tickRow(long now) {}

		boolean sendUnsent() {
			return false;
		}

		boolean dropUnsent() {
			return false;
		}

		/** What the row's tooltip says, when it is reached with the keyboard. */
		List<Component> tooltip() {
			return List.of();
		}

		/** The pointer is on this row (and in the list's sight): it offers its hover box, if it has one. */
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {}

		abstract @Nullable AbstractWidget focusedWidget();
	}

	static final class SettingRow extends Row {
		private static final int SMALL_TEXT_Y = 10;
		private final ConfigScreenHost host;
		private final String key;
		private final Control control;
		private final GlyphButton reset;
		private final @Nullable ResourceLocation icon;
		private boolean enabled = true;
		// what the last frame drew: whether the name and the small text were cut, and where the hover box is offered
		private boolean nameCut;
		private boolean smallCut;
		private int hoverX;
		private int hoverY;
		private int hoverWidth;
		private int hoverHeight;

		SettingRow(ConfigScreenHost host, ConfigEntry entry) {
			this.host = host;
			this.key = entry.key();
			this.control = ConfigControls.forEntry(entry, host.store(), host.font(), () -> {
				ConfigEntry current = host.store().entry(key);
				if (current != null) {
					host.openList(current);
				}
			}, host::typedValueRejected);
			this.reset = new GlyphButton(Glyph.RESET, Component.translatable("jojo_ripples.config.screen.reset"), PaperUi.INK_SOFT,
					() -> host.store().reset(key));
			String iconName = ConfigWidgetRules.iconName(entry);
			this.icon = iconName != null ? ClientModSettingsScreen.toIconPath(iconName) : null;
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			ConfigEntry entry = host.store().entry(key);
			if (entry == null) {
				return;
			}
			Font font = host.font();
			JsonElement pending = host.store().pending(key);
			String needs = ConfigWidgetRules.enabledBy(key);
			ConfigEntry needed = needs != null ? host.store().entry(needs) : null;
			enabled = needed == null || ConfigWidgetRules.isEnabledBy(key, needed);
			boolean canEdit = host.editable(key);
			boolean editable = canEdit && enabled;
			boolean modified = ConfigWidgetRules.isModified(entry);

			int rowTop = top - 1;
			int rowBottom = top + PaperUi.ROW_HEIGHT - 1;
			int rowRight = left + width - 4;
			if (hovering) {
				graphics.fill(left - 2, rowTop, rowRight + 2, rowBottom, PaperUi.HOVER);
			}
			long flash = host.refusalAge(key);
			if (flash >= 0 && flash < REFUSAL_FLASH_MILLIS) {
				int alpha = (int) (0x50 * (1 - flash / (double) REFUSAL_FLASH_MILLIS));
				graphics.fill(left - 2, rowTop, rowRight + 2, rowBottom, alpha << 24 | (PaperUi.ERROR & 0xFFFFFF));
			}
			if (modified) {
				graphics.fill(left - 2, top + 2, left, top + PaperUi.CONTROL_HEIGHT - 2, editable ? PaperUi.ACCENT : PaperUi.INK_FAINT);
			}

			int resetX = rowRight - 14;
			int controlWidth = Math.max(66, Math.min(128, width * 36 / 100));
			int controlX = resetX - 3 - controlWidth;
			control.sync(entry, pending, editable);
			control.place(controlX, top, controlWidth, PaperUi.CONTROL_HEIGHT);
			control.widget().render(graphics, mouseX, mouseY, partialTick);

			reset.visible = modified && editable && pending == null;
			reset.setPosition(resetX, top + 2);
			reset.render(graphics, mouseX, mouseY, partialTick);

			int textX = left + 3;
			if (icon != null) {
				BlitFloat.blit(graphics.pose(), Minecraft.getInstance(), icon, textX, top + 1, 16, 16, 0, 0, 0, 16, 16, 16, 16, BlitFloat.NO_TINT);
				textX += 18;
			}
			boolean restart = entry.restart() != ConfigEntry.Restart.NONE;
			int labelRight = control.leftEdge() - 6;
			int color = !enabled ? PaperUi.INK_FAINT : canEdit ? PaperUi.INK : PaperUi.INK_SOFT;
			// the name on one line and under it the small text; what is cut here the hover box says whole
			String small = ConfigTooltips.smallText(entry);
			String label = PaperUi.label(entry).getString();
			String name = PaperUi.oneLine(font, label, labelRight - (restart ? 11 : 0) - textX);
			nameCut = !name.equals(label);
			int nameY = small.isBlank() ? top + (PaperUi.CONTROL_HEIGHT - 8) / 2 : top;
			PaperUi.text(graphics, font, Component.literal(name), textX, nameY, color);
			// the restart mark belongs to the name, so it sits right after it
			if (restart) {
				PaperUi.glyph(graphics, Glyph.RESTART, textX + font.width(name) + 5, nameY - 1, PaperUi.PENDING);
			}
			hoverX = textX;
			hoverWidth = labelRight - textX;
			if (small.isBlank()) {
				smallCut = false;
				hoverY = nameY - 1;
				hoverHeight = 10;
			}
			else {
				String shown = PaperUi.oneLine(font, small, labelRight - textX);
				smallCut = !shown.equals(small);
				PaperUi.text(graphics, font, Component.literal(shown), textX, top + SMALL_TEXT_Y,
						enabled ? PaperUi.INK_SOFT : PaperUi.INK_FAINT);
				// the name and the small text under it, so a cut name has its box too
				hoverY = top - 1;
				hoverHeight = SMALL_TEXT_Y + 10;
			}
			if (reset.isHovered() && reset.visible) {
				host.showTooltip(List.of(reset.getMessage(), Component.translatable("jojo_ripples.config.screen.default",
						PaperUi.valueText(entry, entry.defaultValue()))));
			}
		}

		@Override
		List<Component> tooltip() {
			ConfigEntry entry = host.store().entry(key);
			return entry == null || reset.isHovered() ? List.of() : ConfigTooltips.forEntry(entry, host.store());
		}

		// the small text's line across the text column (the name's, for a setting with no small text), cut to the list
		@Override
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {
			int top = Math.max(hoverY, listTop);
			int bottom = Math.min(hoverY + hoverHeight, listBottom);
			if (hoverWidth <= 0 || bottom <= top) {
				return;
			}
			boolean name = nameCut;
			boolean small = smallCut;
			tip.offer(this, hoverX, top, hoverWidth, bottom - top, mouseX, mouseY, () -> {
				ConfigEntry entry = host.store().entry(key);
				return entry == null ? List.of() : ConfigTooltips.forHover(entry, host.store(), name, small);
			});
		}

		@Override
		void tickRow(long now) {
			control.tickControl(now);
		}

		@Override
		boolean sendUnsent() {
			if (control.hasUnsentEdit()) {
				control.sendEdit();
				return true;
			}
			return false;
		}

		@Override
		boolean dropUnsent() {
			if (control.hasUnsentEdit()) {
				control.dropEdit();
				return true;
			}
			return false;
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return getFocused() instanceof AbstractWidget widget ? widget : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(control.widget(), reset);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(control.widget(), reset);
		}
	}

	static final class SectionRow extends Row {
		private final ConfigScreenHost host;
		private final List<String> keys;
		private final BooleanSupplier open;
		private final HeaderButton header;
		private final GlyphButton reset;
		private final @Nullable String blockId;
		// a Stand's block: its icon before the name, its part's icon at the end of the line
		private @Nullable StandViews.View stand;

		SectionRow withStand(StandViews.View view) {
			this.stand = view;
			return this;
		}

		SectionRow(ConfigScreenHost host, String id, List<String> keys, Set<String> collapsed) {
			this(host, Component.translatableWithFallback(ConfigWidgetRules.SECTION_TEXT + id, ConfigWidgetRules.fallbackName(id)), keys,
					() -> !collapsed.contains(id), () -> {
						if (!collapsed.remove(id)) {
							collapsed.add(id);
						}
					}, null);
		}

		SectionRow(ConfigScreenHost host, Component title, List<String> keys, BooleanSupplier open, Runnable toggle, @Nullable String blockId) {
			this.host = host;
			this.keys = keys;
			this.open = open;
			this.blockId = blockId;
			this.header = new HeaderButton(title, () -> {
				toggle.run();
				host.rowsChanged();
			});
			this.reset = new GlyphButton(Glyph.RESET, Component.translatable("jojo_ripples.config.screen.reset_section"), PaperUi.INK_SOFT,
					() -> host.confirmResetKeys(title, keys));
		}

		private long modifiedCount() {
			return keys.stream().map(host.store()::entry).filter(entry -> entry != null && ConfigWidgetRules.isShown(entry)
					&& ConfigWidgetRules.isModified(entry)).count();
		}

		// a card's client rows can be reset where its server rows are read only
		private boolean canReset() {
			return keys.stream().anyMatch(key -> {
				ConfigEntry entry = host.store().entry(key);
				return entry != null && ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.isModified(entry) && host.editable(key);
			});
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			int rowRight = left + width - 4;
			long modified = modifiedCount();
			header.open = open.getAsBoolean();
			header.modified = (int) modified;
			header.rowHovered = hovering;
			header.setPosition(left - 2, top - 1);
			header.setWidth(rowRight - left + 4);
			header.render(graphics, mouseX, mouseY, partialTick);
			reset.visible = modified > 0 && canReset();
			reset.setPosition(rowRight - 14, top + 3);
			reset.render(graphics, mouseX, mouseY, partialTick);
			if (reset.isHovered() && reset.visible) {
				host.showTooltip(List.of(reset.getMessage()));
			}
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return getFocused() instanceof AbstractWidget widget ? widget : null;
		}

		// the reset comes first: it sits on top of the header and takes its clicks
		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(reset, header);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(header, reset);
		}

		private final class HeaderButton extends AbstractButton {
			private final Runnable press;
			private boolean open;
			private int modified;
			private boolean rowHovered;

			HeaderButton(Component title, Runnable press) {
				super(0, 0, 100, PaperUi.ROW_HEIGHT, title);
				this.press = press;
			}

			@Override
			public void onPress() {
				press.run();
			}

			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				Font font = host.font();
				int y = getY();
				// the button overlaps the row above by a pixel: only the list's own answer may light it
				if (isHovered() && rowHovered) {
					graphics.fill(getX(), y, getRight(), getBottom(), PaperUi.HOVER);
				}
				if (isFocused()) {
					graphics.renderOutline(getX(), y, width, height, PaperUi.INK);
				}
				PaperUi.glyph(graphics, open ? Glyph.CHEVRON_DOWN : Glyph.CHEVRON_RIGHT, getX() + 3, y + 8, PaperUi.INK_SOFT);
				int textX = getX() + 15 + PaperUi.standIcon(graphics, stand, getX() + 14, y + 4);
				int lineEnd = getRight() - 18;
				int tagWidth = PaperUi.partTag(graphics, font, stand, lineEnd, y + 9);
				lineEnd -= tagWidth > 0 ? tagWidth + 4 : 0;
				String title = PaperUi.oneLine(font, getMessage().getString(), stand == null ? width - 50 : lineEnd - textX - 12);
				Component shown = Component.literal(title).withStyle(net.minecraft.ChatFormatting.BOLD);
				PaperUi.text(graphics, font, shown, textX, y + 9, PaperUi.INK);
				int lineX = textX + 4 + font.width(shown);
				if (!open && modified > 0) {
					String count = Integer.toString(modified);
					PaperUi.text(graphics, font, Component.literal(count), lineX, y + 9, PaperUi.ACCENT);
					lineX += font.width(count) + 4;
				}
				if (lineX < lineEnd) {
					graphics.fill(lineX, y + 13, lineEnd, y + 14, PaperUi.LINE_SOFT);
				}
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		}
	}

	/**
	 * Where the core's sections end and the add-ons' blocks begin, or a search's finds on the Stands' cards: a word on a
	 * line, and nothing to press.
	 */
	static final class DividerRow extends Row {
		private final ConfigScreenHost host;
		private final Component word;

		DividerRow(ConfigScreenHost host, Component word) {
			this.host = host;
			this.word = word;
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			String text = PaperUi.oneLine(font, word.getString(), width - 60);
			// the same span as a section's line, so the two read as one page
			int lineLeft = left + 1;
			int lineRight = left + width - 20;
			int textX = lineLeft + (lineRight - lineLeft - font.width(text)) / 2;
			int lineY = top + 13;
			graphics.fill(lineLeft, lineY, textX - 6, lineY + 1, PaperUi.LINE);
			graphics.fill(textX + font.width(text) + 6, lineY, lineRight, lineY + 1, PaperUi.LINE);
			PaperUi.text(graphics, font, Component.literal(text), textX, top + 9, PaperUi.INK_SOFT);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}

	/** A page a search found (the HUD layout's): one button that opens it. */
	static final class LinkRow extends Row {
		private final PaperAction open;

		LinkRow(ConfigScreenHost host, Component page, Runnable go) {
			this.open = new PaperAction(0, 0, 100, PaperUi.CONTROL_HEIGHT, page, button -> go.run()) {
				@Override
				protected boolean showsChevron() {
					return true;
				}
			};
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			open.setPosition(left, top);
			open.setWidth(width - 6);
			open.render(graphics, mouseX, mouseY, partialTick);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return open.isFocused() ? open : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(open);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(open);
		}
	}

	/** An add-on's own page: its name and small text as a setting's row has them, and in the control's place the button that opens it. */
	static final class PageRow extends Row {
		private final ConfigScreenHost host;
		private final AddonSettingsPages.Page page;
		private final PaperAction open;
		private boolean nameCut;
		private boolean smallCut;
		private int hoverX;
		private int hoverY;
		private int hoverWidth;
		private int hoverHeight;

		PageRow(ConfigScreenHost host, AddonSettingsPages.Page page) {
			this.host = host;
			this.page = page;
			this.open = new PaperAction(0, 0, 80, PaperUi.CONTROL_HEIGHT, Component.translatable("jojo_ripples.config.screen.open_page"),
					button -> host.openPage(page)) {
				@Override
				protected boolean showsChevron() {
					return true;
				}

				// the button says the same on every row: what it opens is the row's name
				@Override
				protected net.minecraft.network.chat.MutableComponent createNarrationMessage() {
					return wrapDefaultNarrationMessage(net.minecraft.network.chat.CommonComponents.joinForNarration(page.name(), getMessage()));
				}
			};
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			int rowRight = left + width - 4;
			if (hovering) {
				graphics.fill(left - 2, top - 1, rowRight + 2, top + PaperUi.ROW_HEIGHT - 1, PaperUi.HOVER);
			}
			int controlWidth = Math.max(66, Math.min(128, width * 36 / 100));
			int controlX = rowRight - 14 - 3 - controlWidth;
			open.setPosition(controlX, top);
			open.setWidth(controlWidth);
			open.render(graphics, mouseX, mouseY, partialTick);

			int textX = left + 3;
			int room = controlX - 6 - textX;
			String full = page.name().getString();
			String name = PaperUi.oneLine(font, full, room);
			nameCut = !name.equals(full);
			String small = page.smallText().getString();
			int nameY = small.isBlank() ? top + (PaperUi.CONTROL_HEIGHT - 8) / 2 : top;
			PaperUi.text(graphics, font, Component.literal(name), textX, nameY, PaperUi.INK);
			hoverX = textX;
			hoverY = nameY - 1;
			hoverWidth = room;
			hoverHeight = 10;
			smallCut = false;
			if (!small.isBlank()) {
				String shown = PaperUi.oneLine(font, small, room);
				smallCut = !shown.equals(small);
				PaperUi.text(graphics, font, Component.literal(shown), textX, top + SettingRow.SMALL_TEXT_Y, PaperUi.INK_SOFT);
				hoverHeight = SettingRow.SMALL_TEXT_Y + 10;
			}
		}

		@Override
		List<Component> tooltip() {
			return page.smallText().getString().isBlank() ? List.of(page.name()) : List.of(page.name(), page.smallText());
		}

		@Override
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {
			int top = Math.max(hoverY, listTop);
			int bottom = Math.min(hoverY + hoverHeight, listBottom);
			if (!nameCut && !smallCut || hoverWidth <= 0 || bottom <= top) {
				return;
			}
			List<Component> lines = new ArrayList<>();
			if (nameCut) {
				lines.add(page.name());
			}
			if (smallCut) {
				lines.add(page.smallText());
			}
			tip.offer(this, hoverX, top, hoverWidth, bottom - top, mouseX, mouseY, () -> lines);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return open.isFocused() ? open : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(open);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(open);
		}
	}

	/** Under the Resolve music row: its folder, and a preview of the chosen file at the chosen volume. */
	static final class ResolveBgmRow extends Row {
		private static final String TEXT = "jojo_ripples.config.screen.resolve_bgm.";
		private final ConfigScreenHost host;
		private final PaperAction folder;
		private final PaperAction preview;
		private @Nullable String failedText;
		private int failedX;
		private int failedY;
		private int failedWidth;

		ResolveBgmRow(ConfigScreenHost host) {
			this.host = host;
			this.folder = new PaperAction(0, 0, 80, PaperUi.CONTROL_HEIGHT, Component.translatable(TEXT + "open_folder"),
					button -> ResolveBgmPreview.openFolder());
			this.preview = new PaperAction(0, 0, 80, PaperUi.CONTROL_HEIGHT, Component.translatable(TEXT + "preview"),
					button -> togglePreview());
		}

		private String chosen() {
			ConfigEntry entry = host.store().entry(ResolveBgmChoice.KEY);
			return entry != null && entry.value().isJsonPrimitive() ? entry.value().getAsString() : ResolveBgmChoice.STAND_OST;
		}

		private void togglePreview() {
			String chosen = chosen();
			if (ResolveBgmPreview.isPlaying(chosen)) {
				ResolveBgmPreview.stop();
				return;
			}
			ResolveBgmPreview.play(chosen, volume());
		}

		private float volume() {
			ConfigEntry volume = host.store().entry(ResolveBgmChoice.VOLUME_KEY);
			int percent = volume != null && volume.value().isJsonPrimitive() ? volume.value().getAsInt() : ResolveBgmChoice.DEFAULT_VOLUME;
			return percent / 100.0F;
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			String chosen = chosen();
			boolean playing = ResolveBgmPreview.isPlaying(chosen);
			// the control column of the row above, so the preview sits under the file it plays
			int rowRight = left + width - 4;
			int controlWidth = Math.max(66, Math.min(128, width * 36 / 100));
			int controlX = rowRight - 14 - 3 - controlWidth;
			preview.active = ResolveBgmChoice.isFileName(chosen);
			preview.setMessage(Component.translatable(TEXT + (playing ? "stop" : "preview")));
			preview.setPosition(controlX, top);
			preview.setWidth(controlWidth);
			preview.render(graphics, mouseX, mouseY, partialTick);
			int folderWidth = Math.min(controlWidth, font.width(folder.getMessage()) + 12);
			int folderX = Math.max(left + 3, controlX - 4 - folderWidth);
			folder.setPosition(folderX, top);
			folder.setWidth(controlX - 4 - folderX);
			folder.render(graphics, mouseX, mouseY, partialTick);
			failedText = null;
			failedWidth = folderX - 6 - (left + 3);
			boolean failed = chosen.equals(ResolveBgmPreview.failed());
			if (failedWidth > 12 && (failed || ResolveBgmPreview.muted(chosen, volume()))) {
				String line = Component.translatable(TEXT + (failed ? "cannot_play" : "muted"), chosen).getString();
				failedX = left + 3;
				failedY = top + (PaperUi.CONTROL_HEIGHT - 8) / 2;
				String shown = PaperUi.oneLine(font, line, failedWidth);
				PaperUi.text(graphics, font, Component.literal(shown), failedX, failedY, failed ? PaperUi.ERROR : PaperUi.INK_SOFT);
				failedText = shown.equals(line) ? null : line;
			}
		}

		// the folder's place on this computer over its button; the failure line, when it had to be cut, all of itself
		@Override
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {
			java.nio.file.Path where = ResolveBgmChoice.gameFolder();
			if (where != null && folder.getY() >= listTop && folder.getBottom() <= listBottom) {
				tip.offer(folder, mouseX, mouseY, () -> List.of(Component.literal(where.toString())));
			}
			String line = failedText;
			if (line != null && failedWidth > 0 && failedY - 1 >= listTop && failedY + 9 <= listBottom) {
				tip.offer(this, failedX, failedY - 1, failedWidth, 10, mouseX, mouseY, () -> List.of(Component.literal(line)));
			}
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return folder.isFocused() ? folder : preview.isFocused() ? preview : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(folder, preview);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(folder, preview);
		}
	}

	/** Above the aura's fine sliders: the way back to the look they started from. */
	static final class StandAuraLookRow extends Row {
		private static final List<String> KEYS = StandAuraSettings.lookParameters().stream()
				.map(parameter -> "standAura." + parameter.name()).toList();
		private final ConfigScreenHost host;
		private final PaperAction back;

		StandAuraLookRow(ConfigScreenHost host) {
			this.host = host;
			this.back = new PaperAction(0, 0, 80, PaperUi.CONTROL_HEIGHT, Component.empty(), button -> host.confirmResetKeys(look(), KEYS));
		}

		private static Component look() {
			return Component.translatable("jojo_ripples.stand_display.aura_style."
					+ ClientModSettings.getSettingsReadOnly().standAura.shape().name().toLowerCase(java.util.Locale.ROOT));
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			back.active = KEYS.stream().map(host.store()::entry).anyMatch(entry -> entry != null && ConfigWidgetRules.isModified(entry));
			back.setMessage(Component.translatable("jojo_ripples.stand_display.aura_back_to_look", look()));
			// from the names to the end of the controls: a look's name needs more room than the controls' column
			back.setPosition(left + 3, top);
			back.setWidth(width - 4 - 14 - 3 - 3);
			back.render(graphics, mouseX, mouseY, partialTick);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return back.isFocused() ? back : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(back);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(back);
		}
	}

	/** A quiet line where a search found nothing. */
	static final class MessageRow extends Row {
		private final ConfigScreenHost host;
		private final Component message;

		MessageRow(ConfigScreenHost host, Component message) {
			this.host = host;
			this.message = message;
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			String shown = PaperUi.oneLine(font, message.getString(), width - 20);
			PaperUi.text(graphics, font, Component.literal(shown), left + (width - 4 - font.width(shown)) / 2, top + 7, PaperUi.INK_SOFT);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}

	/**
	 * A group inside an add-on's block or a Stand's card: lighter than a section. One of many folds, a line to open, and so
	 * does a section's advanced drawer.
	 */
	static final class GroupRow extends Row {
		private static final int GROUP_LINE = 0xFFDDE0E6;
		private final ConfigScreenHost host;
		private final String name;
		private final List<String> keys;
		private final @Nullable FoldButton fold;

		GroupRow(ConfigScreenHost host, String name) {
			this.host = host;
			this.name = name;
			this.keys = List.of();
			this.fold = null;
		}

		/** A group that folds: {@code keys} its rows, whose changes it counts while it is folded. */
		GroupRow(ConfigScreenHost host, String name, List<String> keys, boolean open, Runnable toggle) {
			this.host = host;
			this.name = name;
			this.keys = keys;
			this.fold = new FoldButton(open, () -> {
				toggle.run();
				host.rowsChanged();
			});
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			if (fold != null) {
				fold.rowHovered = hovering;
				fold.setPosition(left - 2, top - 1);
				fold.setWidth(width);
				fold.render(graphics, mouseX, mouseY, partialTick);
				return;
			}
			Font font = host.font();
			String shown = PaperUi.oneLine(font, name, width - 40);
			PaperUi.text(graphics, font, Component.literal(shown), left + 3, top + 10, PaperUi.INK_SOFT);
			int lineX = left + 3 + font.width(shown) + 5;
			graphics.fill(lineX, top + 14, left + width - 20, top + 15, GROUP_LINE);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return fold != null && fold.isFocused() ? fold : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return fold == null ? List.of() : List.of(fold);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return fold == null ? List.of() : List.of(fold);
		}

		private final class FoldButton extends AbstractButton {
			private final boolean open;
			private final Runnable press;
			private boolean rowHovered;

			FoldButton(boolean open, Runnable press) {
				super(0, 0, 100, PaperUi.ROW_HEIGHT, Component.literal(name));
				this.open = open;
				this.press = press;
			}

			@Override
			public void onPress() {
				press.run();
			}

			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				Font font = host.font();
				int x = getX();
				int y = getY();
				if (isHovered() && rowHovered) {
					graphics.fill(x, y, getRight(), getBottom(), PaperUi.HOVER);
				}
				if (isFocused()) {
					graphics.renderOutline(x, y, width, height, PaperUi.INK);
				}
				PaperUi.glyph(graphics, open ? Glyph.CHEVRON_DOWN : Glyph.CHEVRON_RIGHT, x + 3, y + 10, PaperUi.INK_SOFT);
				int textX = x + 14;
				int lineEnd = x + width - 18;
				String shown = PaperUi.oneLine(font, name, lineEnd - textX - 30);
				PaperUi.text(graphics, font, Component.literal(shown), textX, y + 11, PaperUi.INK_SOFT);
				int lineX = textX + font.width(shown) + 5;
				long modified = open ? 0 : keys.stream().map(host.store()::entry)
						.filter(entry -> entry != null && ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.isModified(entry)).count();
				if (modified > 0) {
					String count = Long.toString(modified);
					PaperUi.text(graphics, font, Component.literal(count), lineX, y + 11, PaperUi.ACCENT);
					lineX += font.width(count) + 4;
				}
				if (lineX < lineEnd) {
					graphics.fill(lineX, y + 15, lineEnd, y + 16, GROUP_LINE);
				}
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		}
	}

	static final class PresetRow extends Row {
		private static final int GAP = 3;
		private final ConfigScreenHost host;
		private final List<PaperAction> buttons = new ArrayList<>();
		private final List<CoreConfigPresets.Preset> presets = CoreConfigPresets.entries();
		private final PaperAction defaults;

		PresetRow(ConfigScreenHost host) {
			this.host = host;
			for (CoreConfigPresets.Preset preset : presets) {
				buttons.add(new PaperAction(0, 0, 60, PaperUi.CONTROL_HEIGHT, ConfigTooltips.presetName(preset),
						button -> host.confirmPreset(preset)));
			}
			defaults = new PaperAction(0, 0, 60, PaperUi.CONTROL_HEIGHT, Component.translatable("jojo_ripples.config.preset.defaults"),
					button -> host.confirmPresetDefaults());
			buttons.add(defaults);
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			List<ConfigEntry> entries = host.store().entries();
			// a preset that only sets the defaults is the Defaults button: it is not shown twice
			int shown = 0;
			for (int i = 0; i < buttons.size(); i++) {
				buttons.get(i).visible = i >= presets.size() || !sameAsDefaults(presets.get(i).values(), entries);
				shown += buttons.get(i).visible ? 1 : 0;
			}
			int usable = width - 4 - 2;
			int each = (usable - GAP * (shown - 1)) / Math.max(1, shown);
			int x = left;
			for (int i = 0; i < buttons.size(); i++) {
				PaperAction button = buttons.get(i);
				if (!button.visible) {
					continue;
				}
				button.active = host.editable();
				button.setPosition(x, top);
				button.setWidth(each);
				boolean current = i < presets.size() ? ConfigWidgetRules.holdsValues(presets.get(i).values(), entries)
						: holdsDefaults(entries);
				// the check takes its own room before the label
				button.setLeadingRoom(current ? CHECK_ROOM : 0);
				button.render(graphics, mouseX, mouseY, partialTick);
				if (current) {
					PaperUi.glyph(graphics, Glyph.CHECK, x + 3, top + 4, button.active ? PaperUi.ON : PaperUi.INK_FAINT);
				}
				x += each + GAP;
			}
		}

		private static final int CHECK_ROOM = 11;

		/** Every value the presets set is at its default: the Defaults button is the current one. */
		private boolean holdsDefaults(List<ConfigEntry> entries) {
			java.util.Map<String, JsonElement> defaults = new java.util.HashMap<>();
			for (CoreConfigPresets.Preset preset : presets) {
				for (String key : preset.values().keySet()) {
					ConfigEntry entry = entries.stream().filter(candidate -> candidate.key().equals(key)).findFirst().orElse(null);
					if (entry == null) {
						return false;
					}
					defaults.put(key, entry.defaultValue());
				}
			}
			return ConfigWidgetRules.holdsValues(defaults, entries);
		}

		static boolean sameAsDefaults(java.util.Map<String, JsonElement> values, List<ConfigEntry> entries) {
			if (values.isEmpty()) {
				return false;
			}
			for (var value : values.entrySet()) {
				ConfigEntry entry = entries.stream().filter(candidate -> candidate.key().equals(value.getKey())).findFirst().orElse(null);
				if (entry == null || !entry.defaultValue().equals(value.getValue())) {
					return false;
				}
			}
			return true;
		}

		@Override
		List<Component> tooltip() {
			for (int i = 0; i < buttons.size(); i++) {
				if (buttons.get(i).isFocused()) {
					return lines(i, true);
				}
			}
			return List.of();
		}

		// a preset button has no small text: the button is the item
		@Override
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {
			for (int i = 0; i < buttons.size(); i++) {
				int index = i;
				PaperAction button = buttons.get(i);
				if (button.visible && button.getY() >= listTop && button.getBottom() <= listBottom) {
					tip.offer(button, mouseX, mouseY, () -> lines(index, false));
				}
			}
		}

		private List<Component> lines(int index, boolean named) {
			return index < presets.size() ? ConfigTooltips.forPreset(presets.get(index), host.editable(), named)
					: ConfigTooltips.forPresetDefaults(host.editable(), named);
		}

		@Override
		@Nullable AbstractWidget focusedWidget() {
			return getFocused() instanceof AbstractWidget widget ? widget : null;
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return buttons;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return buttons;
		}
	}
}
