package rotp.core.client.ui.screen.follower;

import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerRow;
import rotp.core.client.creature.ClientCreatureSquad;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformClearButton;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The overall follower panel (總的指令面板), a page of the JoJo menu for the users of a commanding Stand
 * (CreaturePanels#registerCommandingStand): all his followers, nearest first; a click picks a row, and the picked take
 * settings and orders inline (orders to all of them at once, from any distance while they are loaded) or have theirs
 * cancelled. A follower with a page of its own (a dinosaur's) opens it from its row; a permanent lifeform is shown
 * for view only and may be taken off the panel. It asks the server for the rows only
 * while it is open; the server checks all it asks.
 */
public class FollowerRosterScreen extends Screen implements IJojoMenuScreen {
	static final String TEXT = FollowerControls.TEXT;
	private static final int MAX_WIDTH = 340;
	private static final int MAX_HEIGHT = 300;
	private static final int MIN_WIDTH = 200;
	private static final int SIDE_TABS = 60;
	private static final int TALL_HEADER_FROM = 170;
	private static final int FOOTER = 26;
	// rows the list keeps however many orders the picked have; the orders scroll instead
	static final int MIN_LIST_ROWS = 2;
	private static final int ASK_TICKS = 20;
	private static final long NOTICE_MILLIS = 4000;
	// the rows close up after one is taken off: a double click would land on the next one
	private static final long FORGET_SPACING_MILLIS = 500;
	// narrower than this beside the pick buttons, the search takes a row of its own
	private static final int MIN_SEARCH_WIDTH = 80;
	private static final long TOOLTIP_DELAY_MILLIS = 350;
	// kept while the game runs, as the lifeform menu keeps its own
	private static String savedSearch = "";

	private final Tab tab;
	private final FollowerControls controls = new FollowerControls(this::rebuildWidgets, this::ask);
	private final HoverTip hoverTip = HoverTip.onPaper();
	private final Set<UUID> picked = new LinkedHashSet<>();
	private int windowWidth = DEFAULT_WIDTH;
	private int windowHeight = DEFAULT_HEIGHT;
	@Nullable private FollowerRosterList list;
	private double scroll;
	private String controlsKey = "";
	private int seenVersion = -1;
	private int seenNotice;
	private long noticeUntil;
	private int ticks;
	// whether the Clear squad button was laid out: the squad emptying or filling lays the row out again
	private boolean squadShown;
	private boolean answered;
	private long forgetAskedAt;
	private SearchQuery query = SearchQuery.parse(savedSearch);
	@Nullable private PaperKit.Field searchBox;
	@Nullable private LifeformClearButton clearSearchButton;
	private final RowHoverClock rowHover = new RowHoverClock();
	private final FollowerScrollArea ordersArea = new FollowerScrollArea();

	public FollowerRosterScreen(Tab tab) {
		super(Component.translatable(TEXT + "title"));
		this.tab = tab;
	}

	/** Whether the player's Stand commands creatures (the page shows among its pages). */
	public static boolean hasPage(@Nullable StandPower power) {
		return power != null && power.hasPower() && power.getPowerType() != null
				&& CreaturePanels.isCommandingStand(power.getPowerType().getId());
	}

	/** The Order ability aimed at nothing to order: the panel, when no other screen is open. */
	public static void openOnOrder() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.screen == null && hasPage(JojoMenuTabs.getPowerForMenu(PowerClass.STAND))) {
			minecraft.setScreen(new FollowerRosterScreen(JojoMenuTabs.STAND_FOLLOWERS));
		}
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
	public TabCategory getTabCategory() {
		return tab.getCategory();
	}

	@Override
	public Tab getTab() {
		return tab;
	}

	private int headerHeight() {
		return windowHeight >= TALL_HEADER_FROM ? 33 : 21;
	}

	@Override
	protected void init() {
		windowWidth = Math.max(Math.min(MIN_WIDTH, width - 8), Math.min(MAX_WIDTH, width - SIDE_TABS));
		windowHeight = Math.min(MAX_HEIGHT, height - 8);
		int x = getWindowX(this);
		int y = getWindowY(this);
		int left = x + 9;
		int right = x + windowWidth - 9;
		if (list != null) {
			scroll = list.getScrollAmount();
		}
		List<FollowerRow> pickedRows = pickedRows();
		controlsKey = controls.key(pickedRows);
		// above the list: pick all or none, the search beside them (on a row of its own when narrow), then the settings
		// of the picked
		int topY = y + headerHeight() + 2;
		AbstractWidget all = FollowerControls.button(font, Component.translatable(TEXT + "pick_all"), this::pickAll);
		AbstractWidget none = FollowerControls.button(font, Component.translatable(TEXT + "pick_none"), this::pickNone);
		none.active = !picked.isEmpty();
		all.setPosition(left, topY);
		none.setPosition(left + all.getWidth() + 3, topY);
		addRenderableWidget(all);
		addRenderableWidget(none);
		AbstractWidget last = none;
		squadShown = !ClientCreatureSquad.isEmpty();
		if (squadShown) {
			// the world squad Order gathers: emptied here, as a click on each of its creatures would
			last = FollowerControls.button(font, Component.translatable(TEXT + "clear_squad"),
					() -> PacketDistributor.sendToServer(ClFollowerPanelPacket.clearSquad()));
			last.setPosition(none.getRight() + 3, topY);
			addRenderableWidget(last);
		}
		int clearX = right - PaperKit.CONTROL_HEIGHT;
		int searchX = last.getRight() + 6;
		int searchY = topY;
		if (clearX - 4 - searchX < MIN_SEARCH_WIDTH) {
			searchX = left;
			searchY = topY + PaperKit.CONTROL_HEIGHT + 2;
		}
		addSearch(searchX, searchY, clearX);
		int settingsY = searchY + PaperKit.CONTROL_HEIGHT + 3;
		int settingsHeight = FollowerControls.flow(controls.settings(font, pickedRows), left, settingsY, right, true,
				this::addRenderableWidget);
		// under it: the orders of the picked
		List<AbstractWidget> orders = controls.orders(font, minecraft, pickedRows);
		int footerY = y + windowHeight - FOOTER;
		int listY = (settingsHeight > 0 ? settingsY + settingsHeight : searchY + PaperKit.CONTROL_HEIGHT) + 4;
		int ordersHeight = FollowerControls.flow(orders, left, 0, right, false, widget -> {});
		int ordersRoom = ordersRoom(listY, footerY, ordersHeight);
		int ordersRight = ordersRoom < ordersHeight ? right - FollowerScrollArea.BAR_ROOM : right;
		if (ordersRight != right) {
			ordersHeight = FollowerControls.flow(orders, left, 0, ordersRight, false, widget -> {});
		}
		int ordersY = footerY - 3 - ordersRoom;
		ordersArea.clear();
		FollowerControls.flow(orders, left, ordersY, ordersRight, true, widget -> {
			addRenderableWidget(widget);
			ordersArea.add(widget);
		});
		ordersArea.place(left, ordersY, ordersRight, ordersY + ordersRoom, ordersHeight);
		int listBottom = ordersRoom > 0 ? ordersY - 4 : footerY - 2;
		list = addRenderableWidget(new FollowerRosterList(minecraft, this, x + 2, listY, windowWidth - 4,
				Math.max(FollowerRosterList.ROW_HEIGHT, listBottom - listY)));
		list.show(shownRows());
		list.setScrollAmount(scroll);
		int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
		addRenderableWidget(new PaperKit.Action(x + windowWidth - 9 - doneWidth, footerY + 5, doneWidth,
				PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_DONE, this::onClose));
		if (seenVersion < 0) {
			ClientFollowerRoster.clear();
			seenVersion = ClientFollowerRoster.version();
			seenNotice = ClientFollowerRoster.noticeVersion();
			controls.open(minecraft.player);
			ask();
		}
	}

	/**
	 * The height the orders get above the footer: all they need, but never so much that the list keeps less than
	 * {@link #MIN_LIST_ROWS} rows; what does not fit scrolls. 0 for no orders.
	 */
	static int ordersRoom(int listY, int footerY, int ordersHeight) {
		if (ordersHeight <= 0) {
			return 0;
		}
		int most = footerY - 3 - 4 - listY - MIN_LIST_ROWS * FollowerRosterList.ROW_HEIGHT;
		return Mth.clamp(ordersHeight, Math.min(ordersHeight, PaperKit.CONTROL_HEIGHT), Math.max(PaperKit.CONTROL_HEIGHT, most));
	}

	private void ask() {
		PacketDistributor.sendToServer(controls.browse(true, FollowerControls.ids(pickedRows())));
	}

	// the lifeform menu's search: the paper field, its hint (mod: works) and the red cross that clears it
	private void addSearch(int x, int y, int clearX) {
		searchBox = new PaperKit.Field(font, Component.translatable(TEXT + "search"));
		searchBox.setMaxLength(80);
		searchBox.setHint(Component.translatable("jojo_ripples.config.screen.search.hint").withColor(PaperKit.INK_FAINT & 0xFFFFFF));
		searchBox.place(x, y, clearX - 4 - x, PaperKit.CONTROL_HEIGHT);
		searchBox.setValue(savedSearch);
		searchBox.setResponder(value -> {
			savedSearch = value;
			query = SearchQuery.parse(value);
			if (clearSearchButton != null) {
				clearSearchButton.active = !value.isEmpty();
			}
			if (list != null) {
				list.show(shownRows());
			}
		});
		addRenderableWidget(searchBox);
		clearSearchButton = addRenderableWidget(new LifeformClearButton(clearX, y,
				Component.translatable("jojo_ripples.choose_lifeform.clear_search"), () -> {
					if (searchBox != null) {
						searchBox.setValue("");
					}
				}));
		clearSearchButton.active = !savedSearch.isEmpty();
	}

	/** The rows the search keeps, in the server's order. */
	List<FollowerRow> shownRows() {
		return FollowerRosterFilter.shown(ClientFollowerRoster.rows(), query,
				row -> FollowerRosterList.kindName(row).getString(),
				row -> row.standId() != null ? LifeformStandHead.name(row.standId()).getString() : null);
	}

	// a rebuild (the picked changed) keeps the search's keys where they were
	@Override
	protected void rebuildWidgets() {
		boolean typing = searchBox != null && getFocused() == searchBox;
		int cursor = typing ? searchBox.getCursorPosition() : 0;
		super.rebuildWidgets();
		if (typing && searchBox != null) {
			setFocused(searchBox);
			searchBox.moveCursorTo(cursor, false);
		}
	}

	/** The picked rows, as the server last told them, that still take orders (loaded). */
	List<FollowerRow> pickedRows() {
		List<FollowerRow> rows = new ArrayList<>();
		for (FollowerRow row : ClientFollowerRoster.rows()) {
			if (picked.contains(row.id()) && row.orderable()) {
				rows.add(row);
			}
		}
		return rows;
	}

	boolean isPicked(FollowerRow row) {
		return picked.contains(row.id());
	}

	void togglePick(FollowerRow row) {
		if (!row.orderable()) {
			return;
		}
		if (!picked.remove(row.id()) && picked.size() < CreatureOrders.MAX_CREATURES_PER_ORDER) {
			picked.add(row.id());
		}
		controls.stopChoosing();
		rebuildIfChanged();
	}

	// the rows the search keeps, as many as one order may name
	private void pickAll() {
		picked.addAll(FollowerRosterFilter.pickAll(shownRows(), picked, CreatureOrders.MAX_CREATURES_PER_ORDER));
		rebuildIfChanged();
	}

	private void pickNone() {
		picked.clear();
		controls.stopChoosing();
		rebuildIfChanged();
	}

	void openPage(FollowerRow row) {
		if (row.page() && row.orderable()) {
			PacketDistributor.sendToServer(ClFollowerPanelPacket.open(row.id()));
		}
	}

	void forget(FollowerRow row) {
		long now = Util.getMillis();
		if (row.permanent() && now - forgetAskedAt >= FORGET_SPACING_MILLIS) {
			forgetAskedAt = now;
			PacketDistributor.sendToServer(ClFollowerPanelPacket.forget(row.id()));
		}
	}

	private void rebuildIfChanged() {
		if (!controls.key(pickedRows()).equals(controlsKey)) {
			rebuildWidgets();
		}
	}

	/** Ticks since the server's last answer, for the countdowns between answers. */
	long elapsedTicks() {
		return Math.max(0L, (Util.getMillis() - ClientFollowerRoster.receivedAt()) / 50L);
	}

	@Nullable
	Entity liveEntity(FollowerRow row) {
		if (row.entityId() < 0 || minecraft == null || minecraft.level == null) {
			return null;
		}
		Entity entity = minecraft.level.getEntity(row.entityId());
		return entity != null && entity.isAlive() && entity.getUUID().equals(row.id()) ? entity : null;
	}

	Vec3 livePos(FollowerRow row, float partialTick) {
		Entity entity = liveEntity(row);
		return entity != null ? entity.getPosition(partialTick) : row.pos();
	}

	@Override
	public void tick() {
		ticks++;
		if (ticks % ASK_TICKS == 0) {
			ask();
		}
		if (seenVersion != ClientFollowerRoster.version()) {
			seenVersion = ClientFollowerRoster.version();
			answered = true;
			picked.removeIf(id -> {
				FollowerRow row = ClientFollowerRoster.row(id);
				return row == null || !row.orderable();
			});
			if (list != null) {
				list.show(shownRows());
			}
			rebuildIfChanged();
		}
		if (squadShown == ClientCreatureSquad.isEmpty()) {
			rebuildWidgets();
		}
		if (seenNotice != ClientFollowerRoster.noticeVersion()) {
			seenNotice = ClientFollowerRoster.noticeVersion();
			noticeUntil = Util.getMillis() + NOTICE_MILLIS;
		}
		if (!hasPage(JojoMenuTabs.getPowerForMenu(PowerClass.STAND))) {
			onClose();
		}
	}

	@Override
	public void removed() {
		controls.close();
		ClientFollowerRoster.clear();
		super.removed();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (clickTab(mouseX, mouseY, button, this)) {
			return true;
		}
		hoverTip.cancel();
		if (ordersArea.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		// the follower under the pointer before the click, which may rebuild the list
		UUID clickedFollower = hoveredFollower(mouseX, mouseY);
		if (super.mouseClicked(mouseX, mouseY, button)) {
			// a click closes the row's tooltip until the pointer moves to another follower
			rowHover.clicked(clickedFollower);
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		// Page Up / Page Down turn the list's pages even from the search; Home and End stay the field's while it has the keys
		if (ScrollGrip.keyPressed(keyCode, null, ordersArea.grip()) || list != null && list.pageKey(keyCode, getFocused())) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	// the buttons' tooltips on paper, as the rows' and the tabs' (their words are in ink: FollowerControls#tip)
	@Override
	public void setTooltipForNextRenderPass(Tooltip tooltip, ClientTooltipPositioner positioner, boolean override) {
		super.setTooltipForNextRenderPass(tooltip, positioner, override);
		FollowerTooltips.paper();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.blitSprite(PaperKit.WINDOW, getWindowX(this), getWindowY(this), windowWidth, windowHeight);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		ordersArea.render(graphics, mouseX, mouseY);
		int x = getWindowX(this);
		int y = getWindowY(this);
		Component name = title.copy().withStyle(ChatFormatting.BOLD);
		PaperKit.text(graphics, font, name, x + (windowWidth - font.width(name)) / 2, y + 7, PaperKit.INK);
		List<FollowerRow> rows = ClientFollowerRoster.rows();
		if (windowHeight >= TALL_HEADER_FROM && !rows.isEmpty()) {
			String summary = PaperKit.oneLine(font, Component.translatable(TEXT + "summary", rows.size(), picked.size())
					.getString(), windowWidth - 24);
			PaperKit.text(graphics, font, Component.literal(summary), x + (windowWidth - font.width(summary)) / 2, y + 18,
					PaperKit.INK_SOFT);
		}
		graphics.fill(x + 8, y + headerHeight() - 2, x + windowWidth - 8, y + headerHeight() - 1, PaperKit.LINE_SOFT);
		int footerY = y + windowHeight - FOOTER;
		graphics.fill(x + 8, footerY, x + windowWidth - 8, footerY + 1, PaperKit.LINE_SOFT);
		if (list != null && list.children().isEmpty()) {
			Component text = Component.translatable(TEXT + (!rows.isEmpty() ? "no_match" : answered ? "empty" : "loading"));
			String shown = PaperKit.oneLine(font, text.getString(), windowWidth - 40);
			PaperKit.text(graphics, font, Component.literal(shown), x + (windowWidth - font.width(shown)) / 2,
					list.getY() + list.getHeight() / 2 - 4, PaperKit.INK_SOFT);
		}
		renderFooter(graphics, x, footerY);
		renderTabs(graphics, this);
		renderRowTooltip(mouseX, mouseY);
		renderTabTooltip(graphics, this, mouseX, mouseY);
		controls.offerHoverTips(hoverTip, children(), mouseX, mouseY);
		hoverTip.render(graphics, font, mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		return ordersArea.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		hoverTip.cancel();
		return ordersArea.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = ordersArea.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Nullable
	private UUID hoveredFollower(double mouseX, double mouseY) {
		FollowerRosterList.Entry hovered = list != null ? list.entryAt(mouseX, mouseY) : null;
		return hovered != null ? hovered.followerId() : null;
	}

	// a row's tooltip after the pointer rests on it, or at once for the row the keyboard is on; not over its own button
	private void renderRowTooltip(int mouseX, int mouseY) {
		if (list == null) {
			return;
		}
		FollowerRosterList.Entry hovered = list.entryAt(mouseX, mouseY);
		boolean due = rowHover.due(hovered != null ? hovered.followerId() : null, Util.getMillis(), TOOLTIP_DELAY_MILLIS);
		FollowerRosterList.Entry shown = null;
		int anchorX = mouseX;
		if (hovered != null && due && !hovered.overSideButton(mouseX, mouseY)) {
			shown = hovered;
		}
		else if (hovered == null && minecraft.getLastInputType().isKeyboard() && getFocused() == list
				&& list.getFocused() != null) {
			shown = list.getFocused();
			anchorX = getWindowX(this) + windowWidth / 2;
		}
		if (shown == null) {
			return;
		}
		int top = list.topOf(shown);
		if (top + FollowerRosterList.ROW_HEIGHT < list.getY() || top > list.getBottom()) {
			return;
		}
		int wrap = Math.min(230, Math.max(120, width - 40));
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (Component line : FollowerTooltips.colored(shown.tooltip())) {
			lines.addAll(CjkText.split(font, line, wrap));
		}
		int clampedTop = Mth.clamp(top - 2, list.getY(), list.getBottom());
		setTooltipForNextRenderPass(lines, new BelowOrAboveWidgetTooltipPositioner(
				new ScreenRectangle(anchorX, clampedTop, 1, FollowerRosterList.ROW_HEIGHT - 2)), true);
		FollowerTooltips.paper();
	}

	private void renderFooter(GuiGraphics graphics, int x, int footerY) {
		int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
		int room = windowWidth - 18 - doneWidth - 6;
		Component text;
		int color;
		Component notice = ClientFollowerRoster.notice();
		if (notice != null && Util.getMillis() < noticeUntil) {
			text = notice;
			color = ClientFollowerRoster.noticeRefused() ? PaperKit.ERROR : PaperKit.ON;
		}
		else if (!ClientFollowerRoster.rows().isEmpty()) {
			text = Component.translatable(TEXT + (picked.isEmpty() ? "hint_pick" : "hint_order"));
			color = PaperKit.INK_FAINT;
		}
		else {
			return;
		}
		String shown = PaperKit.oneLine(font, text.getString(), room);
		PaperKit.text(graphics, font, Component.literal(shown), x + 9, footerY + 10, color);
	}
}
