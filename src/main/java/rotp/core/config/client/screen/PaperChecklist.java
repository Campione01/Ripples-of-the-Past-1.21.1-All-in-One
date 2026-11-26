package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * A list of tick boxes on paper, one row per item: the box, the item's head icon if it has one, its name, and a second line
 * (its id, or a note). The whole row is the box: a click or Space ticks or unticks it. The rows are the paper list's, so the
 * bar drags, a click on its track turns a page, and Page Up, Page Down, Home and End move it. A search ({@link SearchQuery},
 * name and {@code mod:}) narrows the rows shown.
 * <p>
 * Used by the settings' list cards; meant as well for any core page that picks items of a list (lifeforms, exceptions).
 */
public final class PaperChecklist extends PaperList<PaperChecklist.Row> {
	public static final int ROW_HEIGHT = PaperUi.ROW_HEIGHT;
	private static final int ICON = 16;

	/** A row's head icon, drawn {@code size} pixels square at x, y, inside ROTP's slot frame. */
	@FunctionalInterface
	public interface Icon {
		void render(GuiGraphics graphics, int x, int y, int size);
	}

	/** Which items are ticked, and what a tick does. */
	public interface Ticks {
		boolean isTicked(String id);

		void toggle(String id);

		/** False while the list may not change (read only, or waiting for the server): the boxes are drawn faint. */
		boolean editable();
	}

	/**
	 * One row. {@code detail} is its second line, faint (an id), or in the colour of a warning when {@code warn} (an item
	 * that is no longer offered); {@code modName} is what {@code mod:} also finds it by, besides its id's namespace.
	 */
	public record Item(String id, Component name, @Nullable Component detail, boolean warn, @Nullable Icon icon,
			@Nullable String modName) {
		/** An item shown by its name with its id under it. */
		public static Item of(String id, Component name, @Nullable Icon icon) {
			return new Item(id, name, Component.literal(id), false, icon, null);
		}
	}

	private final Ticks ticks;
	private List<Item> items = List.of();
	private SearchQuery query = SearchQuery.EMPTY;

	public PaperChecklist(Minecraft minecraft, int x, int y, int width, int height, Ticks ticks) {
		super(minecraft, x, y, width, height, ROW_HEIGHT);
		this.ticks = ticks;
	}

	/** The items, in their order; the scroll stays where it is. */
	public void setItems(List<Item> items) {
		this.items = List.copyOf(items);
		refill();
	}

	/** The search typed in the list's field; the list goes back to its top. */
	public void setQuery(String raw) {
		query = SearchQuery.parse(raw);
		refill();
		setScrollAmount(0);
	}

	/** The items the search leaves, in their order. */
	public List<Item> shown() {
		List<Item> shown = new ArrayList<>();
		for (Item item : items) {
			if (query.matchesId(item.name().getString(), item.id(), item.modName())) {
				shown.add(item);
			}
		}
		return shown;
	}

	private void refill() {
		double scroll = getScrollAmount();
		replaceEntries(shown().stream().map(Row::new).toList());
		setScrollAmount(scroll);
	}

	/** The icon a settings source names for an item ({@link ConfigChoiceIcons}), null for none. */
	@Nullable
	public static Icon iconOf(rotp.core.config.editor.ConfigChoices.IconKind kind, String id) {
		return ConfigChoiceIcons.shows(kind) ? (graphics, x, y, size) -> ConfigChoiceIcons.render(graphics, kind, id, x, y, size) : null;
	}

	public final class Row extends ContainerObjectSelectionList.Entry<Row> {
		private final TickBox box;

		Row(Item item) {
			box = new TickBox(item);
		}

		public Item item() {
			return box.item;
		}

		@Override
		public void render(GuiGraphics graphics, int rowIndex, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			box.setPosition(left, top);
			box.setWidth(width);
			box.render(graphics, mouseX, mouseY, partialTick);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.<AbstractWidget>of(box);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.<AbstractWidget>of(box);
		}
	}

	/** The whole row is the tick box, drawn as the paper buttons are: raised, sunken with the ink check when ticked. */
	private final class TickBox extends AbstractButton {
		private final Item item;

		TickBox(Item item) {
			super(0, 0, 100, ROW_HEIGHT - 1, item.name());
			this.item = item;
		}

		@Override
		public void onPress() {
			if (ticks.editable()) {
				ticks.toggle(item.id());
			}
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			active = ticks.editable();
			boolean on = ticks.isTicked(item.id());
			if (isHovered() && active) {
				graphics.fill(getX(), getY(), getRight(), getBottom(), PaperUi.HOVER);
			}
			int boxX = getX() + 4;
			int boxY = getY() + (height - PaperUi.TICK_BOX) / 2;
			PaperUi.tickBox(graphics, boxX, boxY, on, active, isHovered() || isFocused());
			int textX = boxX + PaperUi.TICK_BOX + 6;
			if (item.icon() != null) {
				int frameY = getY() + (height - PaperUi.SLOT_FRAME) / 2;
				PaperUi.slotFrame(graphics, textX, frameY);
				item.icon().render(graphics, textX + 2, frameY + 2, ICON);
				textX += PaperUi.SLOT_FRAME + 4;
			}
			int room = getRight() - 4 - textX;
			var font = Minecraft.getInstance().font;
			String name = PaperUi.oneLine(font, getMessage().getString(), room);
			PaperUi.text(graphics, font, Component.literal(name), textX, getY() + 2, item.warn() ? PaperUi.INK_SOFT : PaperUi.INK);
			if (item.detail() != null) {
				String detail = PaperUi.oneLine(font, item.detail().getString(), room);
				PaperUi.text(graphics, font, Component.literal(detail), textX, getY() + 12, item.warn() ? PaperUi.PENDING : PaperUi.INK_FAINT);
			}
			if (isFocused()) {
				graphics.renderOutline(getX(), getY(), width, height, PaperUi.INK);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			output.add(NarratedElementType.TITLE, CommonComponents.optionStatus(getMessage(), ticks.isTicked(item.id())));
		}
	}
}
