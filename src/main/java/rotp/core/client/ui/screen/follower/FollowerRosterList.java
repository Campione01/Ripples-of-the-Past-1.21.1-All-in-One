package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.GoldExperienceLifeformText;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * The rows of the overall follower panel, in the server's order (nearest first): its portrait, who it is, how far, its
 * age and how long it still counts (a lifeform turns permanent), its orders with their countdown, its settings. A click
 * picks it; a follower with a page of its own has a button that opens it. A permanent lifeform's row is view only: its
 * one button takes it off the panel.
 */
final class FollowerRosterList extends PaperKit.PaperListBase<FollowerRosterList.Entry> {
	static final int ROW_HEIGHT = 30;
	private static final int PORTRAIT = 24;
	private static final int TEXT_X = PORTRAIT + 7;
	private static final int TILE = 0xFFE4E7EC;
	private static final int PAGE_BUTTON = 14;
	private static final String TEXT = FollowerRosterScreen.TEXT;

	private final FollowerRosterScreen screen;

	FollowerRosterList(Minecraft minecraft, FollowerRosterScreen screen, int x, int y, int width, int height) {
		super(minecraft, x, y, width, height, ROW_HEIGHT);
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

	static Component kindName(FollowerRow row) {
		return BuiltInRegistries.ENTITY_TYPE.getOptional(row.type()).map(EntityType::getDescription)
				.orElse(Component.literal(row.type().toString()));
	}

	static Component title(FollowerRow row) {
		return row.name() != null ? Component.empty().append(row.name()).append("  ").append(kindName(row)) : kindName(row);
	}

	final class Entry extends ContainerObjectSelectionList.Entry<Entry> {
		private FollowerRow row;
		private final RowButton button = new RowButton();
		private final PageButton page = new PageButton();
		private final ForgetButton forget = new ForgetButton();

		private Entry(FollowerRow row) {
			this.row = row;
			page.setTooltip(Tooltip.create(Component.translatable(TEXT + "open_page")));
			forget.setTooltip(Tooltip.create(Component.translatable(TEXT + "forget.tooltip")));
		}

		private boolean hasPage() {
			return row.page() && row.orderable();
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = screen.font();
			boolean picked = screen.isPicked(row);
			boolean hasPage = hasPage();
			boolean side = hasPage || row.permanent();
			int rowRight = left + width;
			button.active = row.orderable();
			button.setRectangle(width + 4, ROW_HEIGHT - 2, left - 2, top - 2);
			page.visible = hasPage;
			page.setRectangle(PAGE_BUTTON, PAGE_BUTTON, rowRight - PAGE_BUTTON - 1, top + 6);
			forget.visible = row.permanent();
			forget.setRectangle(PAGE_BUTTON, PAGE_BUTTON, rowRight - PAGE_BUTTON - 1, top + 6);
			if (picked) {
				graphics.fill(left - 2, top - 2, rowRight + 2, top + ROW_HEIGHT - 4, PaperKit.ACCENT_FILL);
				graphics.renderOutline(left - 2, top - 2, width + 4, ROW_HEIGHT - 2, PaperKit.ACCENT);
			}
			else if (hovering && row.orderable()) {
				graphics.fill(left - 2, top - 2, rowRight + 2, top + ROW_HEIGHT - 4, PaperKit.HOVER);
			}
			int tileX = left + 1;
			graphics.fill(tileX - 1, top - 1, tileX + PORTRAIT + 1, top + PORTRAIT + 1, PaperKit.LINE_SOFT);
			graphics.fill(tileX, top, tileX + PORTRAIT, top + PORTRAIT, TILE);
			LifeformPortrait.render(graphics, screen.liveEntity(row), row.type(), tileX, top, PORTRAIT, !row.loaded(),
					partialTick);
			int textX = left + TEXT_X;
			int lineOne = top + 3;
			int lineTwo = top + 14;
			int strong = row.loaded() ? PaperKit.INK : PaperKit.INK_SOFT;
			int soft = row.loaded() ? PaperKit.INK_SOFT : PaperKit.INK_FAINT;
			int right = side ? rowRight - PAGE_BUTTON - 5 : rowRight - 3;
			long elapsed = screen.elapsedTicks();

			// line one: who, and how far
			int oneRight = right;
			LocalPlayer player = minecraft.player;
			Vec3 pos = screen.livePos(row, partialTick);
			String where = player != null && player.level().dimension().location().equals(row.dimension())
					? Component.translatable(TEXT + "distance", Math.round(Math.sqrt(pos.distanceToSqr(player.position()))))
							.getString()
					: GoldExperienceLifeformText.dimensionName(row.dimension()).getString();
			PaperKit.text(graphics, font, Component.literal(where), oneRight - font.width(where), lineOne, soft);
			oneRight -= font.width(where) + 6;
			String name = PaperKit.oneLine(font, title(row).getString(), oneRight - textX);
			PaperKit.text(graphics, font, Component.literal(name), textX, lineOne, strong);

			// line two: its age, how long it still counts, its orders and settings
			int x = textX;
			if (row.age() >= 0) {
				String age = Component.translatable(TEXT + "age", GoldExperienceLifeformText.age(row.age() + elapsed)).getString();
				PaperKit.text(graphics, font, Component.literal(age), x, lineTwo, soft);
				x += font.width(age) + 5;
			}
			if (row.bondLeft() >= 0) {
				long counting = Math.max(0L, row.bondLeft() - elapsed);
				x = pill(graphics, font, x, lineTwo, right, Component.translatable(TEXT + "counts",
						GoldExperienceLifeformText.age(counting)), PaperKit.ACCENT_FILL, PaperKit.ACCENT);
			}
			if (row.permanent()) {
				x = pill(graphics, font, x, lineTwo, right, Component.translatable(TEXT + "permanent"), PaperKit.LINE_SOFT,
						PaperKit.INK_SOFT);
			}
			for (OrderView order : row.orders()) {
				x = pill(graphics, font, x, lineTwo, right, FollowerControls.orderText(order, elapsed), PaperKit.LINE_SOFT,
						PaperKit.INK);
			}
			if (row.follow()) {
				x = pill(graphics, font, x, lineTwo, right, Component.translatable(TEXT + "following"), PaperKit.LINE_SOFT,
						PaperKit.INK_SOFT);
			}
			if (row.mode() != FollowerMode.IDLE) {
				pill(graphics, font, x, lineTwo, right, Component.translatable(row.mode().translationKey()), PaperKit.LINE_SOFT,
						PaperKit.INK_SOFT);
			}
			if (hasPage) {
				page.render(graphics, mouseX, mouseY, partialTick);
			}
			if (row.permanent()) {
				forget.render(graphics, mouseX, mouseY, partialTick);
			}
			if (button.isFocused()) {
				graphics.renderOutline(left - 2, top - 2, width + 4, ROW_HEIGHT - 2, PaperKit.INK);
			}
		}

		private int pill(GuiGraphics graphics, Font font, int x, int y, int right, Component text, int fill, int ink) {
			int pillWidth = font.width(text) + 6;
			if (x + pillWidth > right) {
				return right;
			}
			graphics.fill(x, y - 2, x + pillWidth, y + 9, fill);
			PaperKit.text(graphics, font, text, x + 3, y, ink);
			return x + pillWidth + 4;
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
				super(0, 0, 100, ROW_HEIGHT - 2, Component.empty());
			}

			@Override
			public Component getMessage() {
				return title(row);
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
		private final class ForgetButton extends AbstractButton {
			private ForgetButton() {
				super(0, 0, PAGE_BUTTON, PAGE_BUTTON, Component.translatable(TEXT + "forget"));
			}

			@Override
			public void onPress() {
				screen.forget(row);
			}

			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				int fill = isHoveredOrFocused() ? PaperKit.ACCENT_FILL : PaperKit.PANEL;
				graphics.fill(getX(), getY(), getRight(), getBottom(), fill);
				graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), PaperKit.LINE);
				Component cross = Component.literal("×");
				PaperKit.text(graphics, screen.font(), cross, getX() + (getWidth() - screen.font().width(cross)) / 2 + 1,
						getY() + 3, PaperKit.INK);
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		}

		private final class PageButton extends AbstractButton {
			private PageButton() {
				super(0, 0, PAGE_BUTTON, PAGE_BUTTON, Component.translatable(TEXT + "open_page"));
			}

			@Override
			public void onPress() {
				screen.openPage(row);
			}

			@Override
			protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
				int fill = isHoveredOrFocused() ? PaperKit.ACCENT_FILL : PaperKit.PANEL;
				graphics.fill(getX(), getY(), getRight(), getBottom(), fill);
				graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), PaperKit.LINE);
				// three lines: a page
				for (int i = 0; i < 3; i++) {
					int lineY = getY() + 4 + i * 3;
					graphics.fill(getX() + 4, lineY, getRight() - 4, lineY + 1, PaperKit.INK);
				}
			}

			@Override
			protected void updateWidgetNarration(NarrationElementOutput output) {
				defaultButtonNarrationText(output);
			}
		}
	}
}
