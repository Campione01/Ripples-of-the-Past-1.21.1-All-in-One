package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import rotp.core.config.editor.ConfigChoices.Detail;
import rotp.core.config.editor.ConfigChoices.Mark;
import rotp.core.config.editor.ConfigChoices.Tone;
import rotp.core.config.editor.client.ConfigChecklist.Item;

/**
 * The rows of a marked list's card ({@link rotp.core.config.editor.ConfigChoices#registerMarked}): ROTP's slot frame with
 * the item's icon, its name, its id with the source's verdict in the verdict's colour, and at the right one paper button
 * for no prefix and one per prefix. The stored one is sunken; one the verdict does not allow is only an outline, and its
 * tooltip says why; a stored one it does not allow stays sunken and the verdict says "(invalid)".
 */
final class PaperMarkedList extends PaperList<PaperMarkedList.Row> {
	static final int ROW_HEIGHT = 24;
	private static final String TEXT = "jojo_ripples.config.screen.";
	private static final int BUTTON_HEIGHT = 16;
	private static final int BUTTON_GAP = 2;

	/** What a row asks of the card. */
	interface Marks {
		@Nullable
		String markOf(String id);

		void setMark(String id, @Nullable String prefix);

		boolean editable();
	}

	private final Marks marks;
	private final List<Mark> kinds;
	private final int buttonsWidth;

	PaperMarkedList(Minecraft minecraft, int x, int y, int width, int height, List<Mark> kinds, Marks marks) {
		super(minecraft, x, y, width, height, ROW_HEIGHT);
		this.marks = marks;
		this.kinds = List.copyOf(kinds);
		Font font = minecraft.font;
		int total = buttonWidth(font, Component.translatable(TEXT + "marked.none"));
		for (Mark mark : kinds) {
			total += BUTTON_GAP + buttonWidth(font, Component.translatable(mark.buttonKey()));
		}
		buttonsWidth = total;
	}

	private static int buttonWidth(Font font, Component label) {
		return Math.max(28, font.width(label) + 10);
	}

	void fill(List<Item> items) {
		double scroll = getScrollAmount();
		replaceEntries(items.stream().map(Row::new).toList());
		setScrollAmount(scroll);
	}

	/** A verdict's colour: green taken, purple taken with a limit, amber can be let in, red not taken. */
	static int toneColor(Tone tone) {
		return switch (tone) {
			case ACCEPTED -> PaperUi.ON;
			case LIMITED -> PaperUi.ACCENT;
			case ALLOWABLE -> PaperUi.PENDING;
			case REFUSED -> PaperUi.ERROR;
		};
	}

	/** Whether the prefix may be set on the item: a verdict that blocks it says no, no verdict says yes. */
	static boolean usable(Item item, String prefix) {
		return item.detail() == null || item.detail().usable(prefix);
	}

	final class Row extends ContainerObjectSelectionList.Entry<Row> {
		private final Item item;
		private final List<Choice> buttons = new ArrayList<>();

		Row(Item item) {
			this.item = item;
			buttons.add(new Choice(item, null, Component.translatable(TEXT + "marked.none")));
			for (Mark mark : kinds) {
				buttons.add(new Choice(item, mark.prefix(), Component.translatable(mark.buttonKey())));
			}
		}

		@Override
		public void render(GuiGraphics graphics, int rowIndex, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = Minecraft.getInstance().font;
			int frameY = top + (ROW_HEIGHT - 1 - PaperUi.SLOT_FRAME) / 2;
			PaperUi.slotFrame(graphics, left + 2, frameY);
			ConfigChoiceIcons.render(graphics, item.icon(), item.id(), left + 4, frameY + 2, 16);
			int textX = left + 2 + PaperUi.SLOT_FRAME + 5;
			int buttonsX = left + width - 2 - buttonsWidth;
			int room = buttonsX - 4 - textX;
			String name = PaperUi.oneLine(font, ConfigChecklistScreen.shownName(item), room);
			PaperUi.text(graphics, font, Component.literal(name), textX, top + 2, item.offered() ? PaperUi.INK : PaperUi.INK_SOFT);
			renderSecondLine(graphics, font, textX, top + 12, room);
			int x = buttonsX;
			for (Choice button : buttons) {
				int w = buttonWidth(font, button.getMessage());
				button.setRectangle(w, BUTTON_HEIGHT, x, top + (ROW_HEIGHT - 1 - BUTTON_HEIGHT) / 2);
				button.render(graphics, mouseX, mouseY, partialTick);
				x += w + BUTTON_GAP;
			}
		}

		// the id, then the verdict in its colour; a stored prefix the verdict does not allow adds an amber "(invalid)"
		private void renderSecondLine(GuiGraphics graphics, Font font, int x, int y, int room) {
			if (!item.offered()) {
				String gone = PaperUi.oneLine(font, item.id() + "  " + Component.translatable(TEXT + "checklist.gone").getString(), room);
				PaperUi.text(graphics, font, Component.literal(gone), x, y, PaperUi.PENDING);
				return;
			}
			String id = PaperUi.oneLine(font, item.id(), room);
			PaperUi.text(graphics, font, Component.literal(id), x, y, PaperUi.INK_FAINT);
			int used = font.width(id);
			Detail detail = item.detail();
			if (detail != null && used + 8 < room) {
				String verdict = PaperUi.oneLine(font, Component.translatable(detail.translationKey()).getString(), room - used - 6);
				PaperUi.text(graphics, font, Component.literal(verdict), x + used + 6, y, toneColor(detail.tone()));
				used += 6 + font.width(verdict);
			}
			String stored = marks.markOf(item.id());
			if (stored != null && !usable(item, stored) && used + 8 < room) {
				String invalid = PaperUi.oneLine(font, Component.translatable(TEXT + "marked.invalid").getString(), room - used - 4);
				PaperUi.text(graphics, font, Component.literal(invalid), x + used + 4, y, PaperUi.PENDING);
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.<AbstractWidget>copyOf(buttons);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.<AbstractWidget>copyOf(buttons);
		}
	}

	/** One of a row's buttons: no prefix ({@code prefix} null), or one prefix. */
	private final class Choice extends AbstractButton {
		private final Item item;
		@Nullable
		private final String prefix;

		Choice(Item item, @Nullable String prefix, Component label) {
			super(0, 0, 28, BUTTON_HEIGHT, label);
			this.item = item;
			this.prefix = prefix;
			if (prefix != null && !usable(item, prefix) && item.detail() != null && item.detail().reasonKey(prefix) != null) {
				setTooltip(Tooltip.create(Component.translatable(item.detail().reasonKey(prefix))));
			}
		}

		private boolean chosen() {
			return java.util.Objects.equals(marks.markOf(item.id()), prefix);
		}

		// no prefix is always allowed; a stored prefix stays chosen even where the verdict no longer allows it
		private boolean allowed() {
			return prefix == null || usable(item, prefix);
		}

		@Override
		public void onPress() {
			if (marks.editable() && allowed() && !chosen()) {
				marks.setMark(item.id(), prefix);
			}
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			boolean chosen = chosen();
			active = marks.editable() && allowed() && !chosen;
			PaperUi.Press press = chosen ? PaperUi.Press.SUNKEN : active ? PaperUi.Press.RAISED : PaperUi.Press.OUTLINE;
			PaperUi.pressable(graphics, getX(), getY(), width, height, press, isHovered() && active);
			if (isHovered() && getTooltip() != null) {
				// the reason a mark is not allowed, on the card's paper
				TooltipParams.set(TooltipParams.paperStyle(1));
			}
			Font font = Minecraft.getInstance().font;
			int color = chosen ? PaperUi.INK : active ? PaperUi.INK : PaperUi.INK_FAINT;
			String label = PaperUi.oneLine(font, getMessage().getString(), width - 4);
			PaperUi.text(graphics, font, Component.literal(label), getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2, color);
			if (isFocused()) {
				graphics.renderOutline(getX() - 1, getY() - 1, width + 2, height + 2, PaperUi.INK);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			output.add(NarratedElementType.TITLE, CommonComponents.optionStatus(
					Component.literal(ConfigChecklistScreen.shownName(item) + " ").append(getMessage()), chosen()));
		}
	}
}
