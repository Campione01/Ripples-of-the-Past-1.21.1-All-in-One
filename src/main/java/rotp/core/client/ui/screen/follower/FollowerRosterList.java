package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerRow;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonList;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;
import rotp.core.impl.stands.goldexperience.client.LifeformSlotIcon;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * The rows of the overall follower panel, in the server's order (nearest first), as Choose Lifeform's: the creature in a
 * Hamon slot, who it is, how far, its age and how long it still counts (a lifeform turns permanent), its orders with
 * their countdown, its settings. A click picks it; a follower with a page of its own has a button that opens it. A
 * permanent lifeform's row is view only: its one button takes it off the panel.
 */
public final class FollowerRosterList extends HamonList<FollowerRosterList.Entry> {
	static final int ROW_HEIGHT = HamonLayout.SLOT_PITCH;
	/** A row's slot starts 1 above the row's top, which is 4 below the list's: its first slot is 3 below the list's top. */
	static final int SLOT_TOP = 3;
	private static final int SLOT = HamonLayout.SLOT;
	private static final int TEXT_X = SLOT + 4;
	// the page and remove buttons: vanilla's, as high as the lifeform menu's row buttons
	private static final int SIDE_BUTTON = 20;
	// the words stop this short of the scroll bar
	private static final int BAR_GAP = 4;
	// over the creature, which the inventory drawing puts in front of the slot
	private static final float RING_Z = 300F;
	// half the head's 16 pixels: whole texels at every even GUI scale (the owner's 4K is 6)
	static final int STAND_HEAD = LifeformStandHead.LINE_SIZE;
	static final int STAND_GAP = 6;
	// the fewest pixels of a Stand's name worth showing after its head
	static final int MIN_STAND_NAME = 18;
	private static final String TEXT = FollowerRosterScreen.TEXT;

	private final FollowerRosterScreen screen;

	FollowerRosterList(Minecraft minecraft, FollowerRosterScreen screen, int x, int y, int width, int height) {
		super(minecraft, x, y, width, height, ROW_HEIGHT, screen::theme);
		this.screen = screen;
	}

	/** Shows the server's rows in its order, keeping the entries already shown. */
	void show(List<FollowerRow> rows) {
		Map<UUID, Entry> shown = new HashMap<>();
		children().forEach(entry -> shown.put(entry.row.id(), entry));
		List<Entry> next = new ArrayList<>();
		for (FollowerRow row : rows) {
			Entry entry = shown.get(row.id());
			if (entry != null) {
				entry.row = row;
			}
			next.add(entry != null ? entry : new Entry(row));
		}
		Entry focused = getFocused();
		replaceEntries(next);
		if (focused != null && !next.contains(focused)) {
			setFocused(null);
		}
		if (getScrollAmount() > getMaxScroll()) {
			setScrollAmount(getMaxScroll());
		}
	}

	/**
	 * How wide a row's Stand (its head and name) is drawn after its title, {@code available} wide between them: whole when
	 * both fit, else the Stand keeps at least half or what the title leaves, cut to fit; 0 when not even its head and a few
	 * letters fit (the title keeps the line).
	 */
	static int standRoom(int available, int titleWidth, int standNameWidth) {
		int whole = STAND_HEAD + 2 + standNameWidth;
		if (titleWidth + STAND_GAP + whole <= available) {
			return whole;
		}
		int room = Math.min(whole, Math.max((available - STAND_GAP) / 2, available - STAND_GAP - titleWidth));
		return room >= STAND_HEAD + 2 + MIN_STAND_NAME ? room : 0;
	}

	@Nullable
	Entry entryAt(double mouseX, double mouseY) {
		return isMouseOver(mouseX, mouseY) ? getEntryAtPosition(mouseX, mouseY) : null;
	}

	int topOf(Entry entry) {
		return getRowTop(children().indexOf(entry));
	}

	static Component kindName(FollowerRow row) {
		return BuiltInRegistries.ENTITY_TYPE.getOptional(row.type()).map(EntityType::getDescription)
				.orElse(Component.literal(row.type().toString()));
	}

	static Title title(FollowerRow row) {
		return title(row.name(), () -> kindName(row));
	}

	/** Who a row is: its name, then its kind's name (lighter) when that says something more. */
	public record Title(Component name, @Nullable Component kind) {
		static final String GAP = "  ";

		/** As one line, for the tooltip and narration: the kind's name in {@code kindColor}. */
		public Component line(int kindColor) {
			return kind == null ? name
					: Component.empty().append(name).append(GAP).append(kind.copy().withColor(kindColor & 0xFFFFFF));
		}
	}

	/**
	 * Its own name and its kind's, or one of them when they are the same name: a gene copy carries its kind's name as
	 * its own, and its row read "狼  狼" (R773 G5-D10). A blank name is no name. The copy's marks stay on the second line.
	 */
	public static Title title(@Nullable Component name, Supplier<Component> kindName) {
		Component kind = kindName.get();
		if (name == null || isBlank(name)) {
			return new Title(kind, null);
		}
		return sameName(name, kind) ? new Title(name, null) : new Title(name, kind);
	}

	// a name made from the kind's own words is the kind's name in any language; else the words, around spaces aside
	private static boolean sameName(Component name, Component kind) {
		if (name.getContents() instanceof TranslatableContents own && kind.getContents() instanceof TranslatableContents kinds) {
			return own.getKey().equals(kinds.getKey());
		}
		return name.getString().strip().equals(kind.getString().strip());
	}

	private static boolean isBlank(Component name) {
		return !(name.getContents() instanceof TranslatableContents) && name.getString().isBlank();
	}

	@Nullable
	private static EntitySubtype<?> subtype(FollowerRow row) {
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(row.type()).orElse(null);
		return type != null ? EntitySubtype.base(type) : null;
	}

	private static void text(GuiGraphics graphics, Font font, HamonTheme theme, String text, int x, int y, int rgb) {
		HamonWindow.text(graphics, font, theme, Component.literal(text), x, y, rgb);
	}

	final class Entry extends ContainerObjectSelectionList.Entry<Entry> {
		private FollowerRow row;
		private final RowButton button = new RowButton();
		private final PageButton page = new PageButton();
		private final ForgetButton forget = new ForgetButton();

		private Entry(FollowerRow row) {
			this.row = row;
			page.setTooltip(FollowerControls.tip(Component.translatable(TEXT + "open_page")));
			forget.setTooltip(FollowerControls.tip(Component.translatable(TEXT + "forget.tooltip")));
		}

		private boolean hasPage() {
			return row.page() && row.orderable();
		}

		UUID followerId() {
			return row.id();
		}

		/** Whether the pointer is on the row's own button (its page, or a permanent one's remove), which has its own tooltip. */
		boolean overSideButton(double mouseX, double mouseY) {
			return hasPage() && page.isMouseOver(mouseX, mouseY) || row.permanent() && forget.isMouseOver(mouseX, mouseY);
		}

		/** All the row says and cannot fit, for its tooltip. */
		List<Component> tooltip() {
			LocalPlayer player = minecraft.player;
			Vec3 pos = screen.livePos(row, 1.0F);
			MutableComponent place = Component.translatable(TEXT + "tooltip.place",
					GoldExperienceLifeformText.dimensionName(row.dimension()), GoldExperienceLifeformText.coordinates(pos));
			if (player != null && player.level().dimension().location().equals(row.dimension())) {
				place.append(FollowerRosterLine.SEPARATOR).append(Component.translatable(TEXT + "distance",
						Math.round(Math.sqrt(pos.distanceToSqr(player.position())))));
			}
			return FollowerTooltips.row(row, screen.elapsedTicks(), title(row).line(FollowerTooltips.KIND), LifeformStandHead::name,
					place, screen.isPicked(row));
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = screen.font();
			HamonTheme theme = screen.theme();
			boolean hasPage = hasPage();
			boolean side = hasPage || row.permanent();
			int slotY = top - 1;
			int rowRight = left + width - BAR_GAP;
			button.active = row.orderable();
			button.setRectangle(width - BAR_GAP, SLOT, left, slotY);
			int sideX = rowRight - SIDE_BUTTON;
			int sideY = slotY + (SLOT - SIDE_BUTTON) / 2;
			page.visible = hasPage;
			page.setRectangle(SIDE_BUTTON, SIDE_BUTTON, sideX, sideY);
			forget.visible = row.permanent();
			forget.setRectangle(SIDE_BUTTON, SIDE_BUTTON, sideX, sideY);

			// the creature in a Hamon slot: gold while picked, closed while it takes no orders
			HamonWindow.slot(graphics, theme, left, slotY, FollowerRosterLine.slot(screen.isPicked(row), row.orderable()));
			LifeformSlotIcon.render(graphics, subtype(row), screen.liveEntity(row), left, slotY);
			boolean cursorOn = hovering && row.orderable() || button.isFocused();
			if (cursorOn) {
				graphics.pose().pushPose();
				graphics.pose().translate(0, 0, RING_Z);
				HamonWindow.slotHover(graphics, theme, left, slotY);
				graphics.pose().popPose();
			}
			int textX = left + TEXT_X;
			int lineOne = slotY + 4;
			int lineTwo = slotY + 15;
			int strong = cursorOn ? theme.heading : row.orderable() ? theme.text : theme.soft;
			int soft = theme.soft;
			int right = side ? sideX - 6 : rowRight;
			long elapsed = screen.elapsedTicks();

			// line one: who, its Stand (its own head and its name) when there is room, and how far
			int oneRight = right;
			LocalPlayer player = minecraft.player;
			Vec3 pos = screen.livePos(row, partialTick);
			String where = player != null && player.level().dimension().location().equals(row.dimension())
					? Component.translatable(TEXT + "distance", Math.round(Math.sqrt(pos.distanceToSqr(player.position()))))
							.getString()
					: GoldExperienceLifeformText.dimensionName(row.dimension()).getString();
			text(graphics, font, theme, where, oneRight - font.width(where), lineOne, soft);
			oneRight -= font.width(where) + 6;
			Title title = title(row);
			String titleText = title.name().getString();
			// the kind's name after its own, lighter; the first to go when the line is short
			String kindText = title.kind() != null ? Title.GAP + title.kind().getString() : null;
			int kindWidth = kindText != null ? font.width(kindText) : 0;
			ResourceLocation stand = row.standId();
			String standName = stand != null ? LifeformStandHead.name(stand).getString() : null;
			int standRoom = standName != null
					? standRoom(oneRight - textX, font.width(titleText) + kindWidth, font.width(standName)) : 0;
			int titleRoom = oneRight - textX - (standRoom > 0 ? standRoom + STAND_GAP : 0);
			boolean kindShown = kindText != null && font.width(titleText) + kindWidth <= titleRoom;
			String name = PaperKit.oneLine(font, titleText, titleRoom - (kindShown ? kindWidth : 0));
			text(graphics, font, theme, name, textX, lineOne, strong);
			int titleEnd = textX + font.width(name);
			if (kindShown) {
				text(graphics, font, theme, kindText, titleEnd, lineOne, soft);
				titleEnd += kindWidth;
			}
			if (standRoom > 0) {
				int standX = titleEnd + STAND_GAP;
				LifeformStandHead.render(graphics, stand, standX, lineOne - 1, STAND_HEAD);
				String shownStand = PaperKit.oneLine(font, standName, standRoom - STAND_HEAD - 2);
				text(graphics, font, theme, shownStand, standX + STAND_HEAD + 2, lineOne, soft);
			}

			// line two, in plain words: its age, how long it still counts, its orders and settings
			List<FollowerRosterLine.Segment> segments = FollowerRosterLine.segments(row, elapsed, strong, soft, theme.heading);
			int[] widths = segments.stream().mapToInt(segment -> font.width(segment.text())).toArray();
			int separator = font.width(FollowerRosterLine.SEPARATOR);
			int shown = FollowerRosterLine.fitting(widths, textX, right, separator);
			int x = textX;
			for (int i = 0; i < shown; i++) {
				if (i > 0) {
					text(graphics, font, theme, FollowerRosterLine.SEPARATOR, x, lineTwo, soft);
					x += separator;
				}
				HamonWindow.text(graphics, font, theme, segments.get(i).text(), x, lineTwo, segments.get(i).color());
				x += widths[i];
			}
			if (hasPage) {
				page.render(graphics, mouseX, mouseY, partialTick);
			}
			if (row.permanent()) {
				forget.render(graphics, mouseX, mouseY, partialTick);
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return hasPage() ? List.of(page, button) : row.permanent() ? List.of(forget, button) : List.of(button);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return hasPage() ? List.of(page, button) : row.permanent() ? List.of(forget, button) : List.of(button);
		}

		private final class RowButton extends AbstractButton {
			private RowButton() {
				super(0, 0, 100, SLOT, Component.empty());
			}

			@Override
			public Component getMessage() {
				return title(row).line(FollowerTooltips.KIND);
			}

			@Override
			public void onPress() {
				screen.togglePick(row);
			}

			// the row draws itself; the button only takes the click, the keys and the focus
			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		}

		// a permanent lifeform's one action: off the panel, the creature left as it is
		private final class ForgetButton extends Button {
			private ForgetButton() {
				super(0, 0, SIDE_BUTTON, SIDE_BUTTON, Component.translatable(TEXT + "forget"), button -> {}, DEFAULT_NARRATION);
			}

			@Override
			public void onPress() {
				screen.forget(row);
			}

			// vanilla's button; a cross instead of its long name (the tooltip says it)
			@Override
			public void renderString(GuiGraphics graphics, Font font, int color) {
				Component cross = Component.literal("×");
				graphics.drawString(font, cross, getX() + (getWidth() - font.width(cross)) / 2 + 1, getY() + (getHeight() - 8) / 2,
						color);
			}
		}

		private final class PageButton extends Button {
			private PageButton() {
				super(0, 0, SIDE_BUTTON, SIDE_BUTTON, Component.translatable(TEXT + "open_page"), button -> {}, DEFAULT_NARRATION);
			}

			@Override
			public void onPress() {
				screen.openPage(row);
			}

			// vanilla's button; the settings' chevron instead of its long name, with the shadow vanilla's words have
			@Override
			public void renderString(GuiGraphics graphics, Font font, int color) {
				int x = getX() + (getWidth() - 9) / 2 + 1;
				int y = getY() + (getHeight() - 9) / 2;
				PaperKit.glyph(graphics, PaperKit.Glyph.CHEVRON_RIGHT, x + 1, y + 1, color & 0xFF000000 | (color & 0xFCFCFC) >> 2);
				PaperKit.glyph(graphics, PaperKit.Glyph.CHEVRON_RIGHT, x, y, color);
			}
		}
	}
}
