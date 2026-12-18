package rotp.core.client.standskin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.client.ui.ClassicLook;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.StandSkinPresets;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The Stands beside the skins tab's window, to show the skins of any of them (StandSkinsScreen's browsing): the player's
 * own first, then every Stand that has skins, by their names; a search over names, ids and mods while there is room.
 */
final class StandBrowseList {
	private static final int CLASSIC_INK = 0xFF000000;
	private static final int CLASSIC_CHOSEN = 0x40000000;
	private static final int CLASSIC_HOVER = 0x20000000;
	private static final int THIN_BAR = 2;
	private static String savedSearch = "";
	private static long iconSecond = -1;
	@Nullable
	private static GuiIcon icon;

	record Row(StandType stand, Component name, String id) {}

	private final StandSkinsScreen screen;
	private final Font font;
	final PaperKit.Field search;
	private List<Row> all = List.of();
	private List<Row> shown = List.of();
	private SearchQuery query = SearchQuery.parse(savedSearch);
	private boolean searchShown = true;
	private int scroll;
	private int x;
	private int y;
	private int width;
	private int height;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return scroll;
		}

		@Override
		public double max() {
			return maxScroll();
		}

		@Override
		public double viewport() {
			return rowsBottom() - rowsTop();
		}

		@Override
		public void scrollTo(double amount) {
			setScroll((int) Math.round(amount));
		}
	}, 12);

	StandBrowseList(StandSkinsScreen screen, Font font) {
		this.screen = screen;
		this.font = font;
		this.search = new PaperKit.Field(font, Component.translatableWithFallback(StandSkinsScreen.PRESETS + "search", "Search Stands"));
		search.setHint(Component.translatable("jojo_ripples.config.screen.search.hint"));
		search.setValue(savedSearch);
		search.setResponder(value -> {
			savedSearch = value;
			query = SearchQuery.parse(value);
			filter();
			setScroll(0);
		});
	}

	/** The Stands whose skins can be shown: those with a skin loaded, each once, in the order the mods add them. */
	static List<StandType> stands() {
		Map<ResourceLocation, StandType> stands = new LinkedHashMap<>();
		StandType.getAllEnabledStands().forEach(stand -> {
			if (!StandSkinsLoader.getInstance().getStandSkinsView(stand.getId()).isEmpty()) {
				stands.putIfAbsent(stand.getId(), stand);
			}
		});
		return List.copyOf(stands.values());
	}

	/** A Stand's icon a second at a time, for a tab that browses them all. */
	@Nullable
	static GuiIcon cycledIcon() {
		long second = Util.getMillis() / 1000;
		if (second != iconSecond) {
			// render thread only: the Stands are looked up once a second, not on every frame each tab is drawn
			iconSecond = second;
			List<StandType> stands = stands();
			StandSkin skin = stands.isEmpty() ? null
					: StandSkinsLoader.getInstance().getDefaultSkin(stands.get((int) (second % stands.size())).getId());
			icon = skin != null ? skin.getStandIcon() : null;
		}
		return icon;
	}

	/** The rows anew, the player's own Stand first when he has one. */
	void refresh(@Nullable StandType own) {
		List<Row> rows = new ArrayList<>();
		if (own != null) {
			rows.add(row(own));
		}
		for (StandType stand : stands()) {
			if (stand != own) {
				rows.add(row(stand));
			}
		}
		all = List.copyOf(rows);
		filter();
	}

	private static Row row(StandType stand) {
		return new Row(stand, stand.name.get(), stand.getId().toString());
	}

	private void filter() {
		shown = shownRows(all, query, searchShown);
	}

	/** The rows the column lists: those the search finds while it shows, all of them where there is no room for it. */
	static List<Row> shownRows(List<Row> all, SearchQuery query, boolean searchShown) {
		if (!searchShown) {
			return all;
		}
		return all.stream().filter(row -> query.matchesId(row.name().getString(), row.id(),
				SearchQuery.modName(SearchQuery.namespace(row.id())))).toList();
	}

	/** Places the column this frame; the search shows only where the names do. */
	void layout(int x, int y, int width, int height, boolean visible) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		boolean names = visible && StandBrowseLayout.showsNames(width);
		search.visible = names;
		search.active = names;
		if (names != searchShown) {
			searchShown = names;
			filter();
		}
		if (names) {
			search.place(x + StandBrowseLayout.PAD, y + StandBrowseLayout.PAD, width - 2 * StandBrowseLayout.PAD,
					StandBrowseLayout.SEARCH_HEIGHT);
		}
		setScroll(scroll);
	}

	private boolean names() {
		return StandBrowseLayout.showsNames(width);
	}

	private int rowsTop() {
		return StandBrowseLayout.rowsTop(y, width);
	}

	private int rowsBottom() {
		return y + height - StandBrowseLayout.PAD;
	}

	private int rowsLeft() {
		return x + (names() ? StandBrowseLayout.PAD : 4);
	}

	private int barWidth() {
		return names() && !ClassicLook.on() ? PaperKit.SCROLL_BAR_WIDTH : THIN_BAR;
	}

	private int barX() {
		return x + width - (names() ? StandBrowseLayout.PAD : 3) - barWidth();
	}

	private int rowsRight() {
		return barX() - (names() ? 2 : 0);
	}

	private int maxScroll() {
		return Math.max(0, shown.size() * StandBrowseLayout.ROW_HEIGHT - (rowsBottom() - rowsTop()));
	}

	private void setScroll(int scroll) {
		this.scroll = Mth.clamp(scroll, 0, maxScroll());
	}

	/** Scrolls the column so this Stand's row is in sight. */
	void keepInSight(StandType stand) {
		for (int i = 0; i < shown.size(); i++) {
			if (shown.get(i).stand() == stand) {
				int top = i * StandBrowseLayout.ROW_HEIGHT;
				int view = rowsBottom() - rowsTop();
				if (top < scroll) {
					setScroll(top);
				}
				else if (top + StandBrowseLayout.ROW_HEIGHT > scroll + view) {
					setScroll(top + StandBrowseLayout.ROW_HEIGHT - view);
				}
				return;
			}
		}
	}

	boolean isOver(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	@Nullable
	private Row rowAt(double mouseX, double mouseY) {
		if (mouseX < rowsLeft() || mouseX >= rowsRight() || mouseY < rowsTop() || mouseY >= rowsBottom()) {
			return null;
		}
		int index = (int) ((mouseY - rowsTop() + scroll) / StandBrowseLayout.ROW_HEIGHT);
		return index >= 0 && index < shown.size() ? shown.get(index) : null;
	}

	void render(GuiGraphics gui, int mouseX, int mouseY, StandType chosen, @Nullable StandType own) {
		StandSkinsScreen.renderPanel(gui, x, y, width, height);
		boolean classic = ClassicLook.on();
		int left = rowsLeft();
		int right = rowsRight();
		int top = rowsTop();
		int bottom = rowsBottom();
		Row hovered = rowAt(mouseX, mouseY);
		gui.enableScissor(left, top, right, bottom);
		for (int i = scroll / StandBrowseLayout.ROW_HEIGHT; i < shown.size(); i++) {
			int rowY = top + i * StandBrowseLayout.ROW_HEIGHT - scroll;
			if (rowY >= bottom) {
				break;
			}
			Row row = shown.get(i);
			if (row.stand() == chosen) {
				gui.fill(left, rowY, right, rowY + StandBrowseLayout.ROW_HEIGHT, classic ? CLASSIC_CHOSEN : PaperKit.PANEL);
			}
			else if (row == hovered) {
				gui.fill(left, rowY, right, rowY + StandBrowseLayout.ROW_HEIGHT, classic ? CLASSIC_HOVER : PaperKit.HOVER);
			}
			renderRow(gui, row, left + 1, rowY, right, row.stand() == own, classic);
		}
		gui.disableScissor();
		grip.bar(barX(), top, barWidth(), bottom - top).area(left, top, right, bottom);
		if (names() && !classic) {
			grip.renderPaper(gui, mouseX, mouseY);
		}
		else {
			grip.renderThin(gui, 0x30000000, 0xA0000000);
		}
	}

	private void renderRow(GuiGraphics gui, Row row, int left, int rowY, int right, boolean own, boolean classic) {
		ResourceLocation standId = row.stand().getId();
		Optional<ResourceLocation> pick = StandSkinsScreen.loadedPick(standId);
		StandSkin skin = own ? StandSkinsLoader.getCurSkin()
				: StandSkinsLoader.getInstance().getSkinFromId(standId, pick);
		StandSkinsScreen.renderSkinIcon(gui, skin, left + 8, rowY + StandBrowseLayout.ROW_HEIGHT / 2, 16);
		if (pick.isPresent()) {
			// the skins tab's own tick, small on the icon's corner: a skin is picked for this Stand
			RenderSystem.enableBlend();
			BlitFloat.blit(gui.pose(), Minecraft.getInstance(), StandSkinsScreen.TEXTURE_ELEMENTS,
					left + 9, rowY + 10, 9, 9, 0,
					213, 18, 16, 16, 512, 512,
					BlitFloat.NO_TINT);
			RenderSystem.disableBlend();
		}
		if (!names()) {
			return;
		}
		int textLeft = left + 16 + 4;
		List<FormattedCharSequence> lines = CjkText.split(font, row.name(), Math.max(8, right - textLeft - 2));
		int shownLines = Math.min(2, lines.size());
		int textY = rowY + (StandBrowseLayout.ROW_HEIGHT - shownLines * 9) / 2 + 1;
		for (int i = 0; i < shownLines; i++) {
			gui.drawString(font, lines.get(i), textLeft, textY + i * 9, classic ? CLASSIC_INK : PaperKit.INK, false);
		}
	}

	/** The name of the Stand under the mouse, when the column does not show all of it. */
	@Nullable
	Component hoverName(int mouseX, int mouseY) {
		Row row = rowAt(mouseX, mouseY);
		if (row == null) {
			return null;
		}
		if (names()) {
			int textWidth = Math.max(8, rowsRight() - (rowsLeft() + 1 + 16 + 4) - 2);
			if (CjkText.split(font, row.name(), textWidth).size() <= 2) {
				return null;
			}
		}
		return row.name();
	}

	boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (grip.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		Row row = button == 0 ? rowAt(mouseX, mouseY) : null;
		if (row != null) {
			screen.showStand(row.stand());
			return true;
		}
		return false;
	}

	boolean mouseScrolled(double mouseX, double mouseY, double delta) {
		if (!isOver(mouseX, mouseY)) {
			return false;
		}
		setScroll(scroll - (int) Math.round(delta * StandBrowseLayout.ROW_HEIGHT));
		return true;
	}

	boolean mouseDragged(double mouseY, int button) {
		return grip.mouseDragged(mouseY, button);
	}

	boolean mouseReleased(int button) {
		return grip.mouseReleased(button);
	}

	ScrollGrip grip() {
		return grip;
	}
}
