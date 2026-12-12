package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudLayoutText;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.ClientModSettings.HudPlacement;
import rotp.core.config.client.screen.ConfigControls.GlyphButton;
import rotp.core.config.client.screen.ConfigControls.PaperAction;
import rotp.core.config.client.screen.PaperUi.Glyph;

/**
 * The HUD layout page's list: a heading per module, the core's first, and under it a row per element with its name, a mark
 * when the player moved or sized it, its Edit button and its reset. A search ({@link SearchQuery}: the element's name or
 * id, {@code mod:} for its module) keeps the rows it finds; a module whose name it finds keeps all its rows.
 */
final class HudLayoutRows extends PaperList<HudLayoutRows.Row> {
	private static final String TEXT = "jojo_ripples.hud_layout.";
	private static final int MARK = 3;

	private final HudLayoutScreen host;

	HudLayoutRows(Minecraft minecraft, HudLayoutScreen host, int x, int y, int width, int height) {
		super(minecraft, x, y, width, height, PaperUi.ROW_HEIGHT);
		this.host = host;
	}

	/** Every element in the list's order: the core's in the order of its HUD, then each add-on's by name, by module name. */
	static List<HudSpec> ordered(Collection<HudSpec> specs) {
		List<HudSpec> core = new ArrayList<>();
		List<HudSpec> addons = new ArrayList<>();
		for (HudSpec spec : specs) {
			(spec.isCore() ? core : addons).add(spec);
		}
		List<String> coreOrder = List.of(CoreHudLayout.ALL);
		core.sort(Comparator.comparingInt((HudSpec spec) -> {
			int index = coreOrder.indexOf(spec.id());
			return index < 0 ? Integer.MAX_VALUE : index;
		}).thenComparing(spec -> HudLayoutText.name(spec).getString(), String.CASE_INSENSITIVE_ORDER));
		addons.sort(Comparator.comparing((HudSpec spec) -> moduleName(spec.module()), String.CASE_INSENSITIVE_ORDER)
				.thenComparing(HudSpec::module)
				.thenComparing(spec -> HudLayoutText.name(spec).getString(), String.CASE_INSENSITIVE_ORDER)
				.thenComparing(HudSpec::id));
		List<HudSpec> ordered = new ArrayList<>(core);
		ordered.addAll(addons);
		return ordered;
	}

	static String moduleName(String module) {
		return HudSpec.CORE.equals(module) ? Component.translatable(TEXT + "group.core").getString() : PaperUi.blockName(module);
	}

	void rebuild(String search) {
		double scroll = getScrollAmount();
		SearchQuery query = SearchQuery.parse(search);
		Map<String, List<HudSpec>> modules = new LinkedHashMap<>();
		for (HudSpec spec : ordered(HudLayout.specs())) {
			modules.computeIfAbsent(spec.module(), unused -> new ArrayList<>()).add(spec);
		}
		List<Row> rows = new ArrayList<>();
		modules.forEach((module, specs) -> {
			String name = moduleName(module);
			boolean whole = !query.isEmpty() && query.matches(List.of(name, module), List.of(module, name));
			List<HudSpec> found = specs.stream().filter(spec -> whole || query.matches(
					List.of(HudLayoutText.name(spec).getString(), spec.id()),
					List.of(SearchQuery.namespace(spec.id()), module, name))).toList();
			if (!found.isEmpty()) {
				rows.add(new GroupRow(name));
				found.forEach(spec -> rows.add(new ElementRow(spec)));
			}
		});
		if (rows.isEmpty()) {
			rows.add(new MessageRow(Component.translatable(TEXT + (query.isEmpty() ? "empty" : "no_match"))));
		}
		replaceEntries(rows);
		setScrollAmount(scroll);
	}

	@Nullable
	Row rowAt(double mouseX, double mouseY) {
		return isMouseOver(mouseX, mouseY) ? getEntryAtPosition(mouseX, mouseY) : null;
	}

	abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
		/** The pointer is on this row, in the list's sight: it offers its hover box, if it has one. */
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {}
	}

	/** A module's name, bold, with a line after it; nothing to press. */
	final class GroupRow extends Row {
		private final String name;

		GroupRow(String name) {
			this.name = name;
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			int lineEnd = left + width - 4;
			String shown = PaperUi.oneLine(font, name, width - 30);
			Component bold = Component.literal(shown).withStyle(ChatFormatting.BOLD);
			PaperUi.text(graphics, font, bold, left + 3, top + 9, PaperUi.INK);
			int lineX = left + 3 + font.width(bold) + 4;
			if (lineX < lineEnd) {
				graphics.fill(lineX, top + 13, lineEnd, top + 14, PaperUi.LINE_SOFT);
			}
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

	/** An element: its name, the mark of a placed one (with its size when not 100%), Edit, and its reset. */
	final class ElementRow extends Row {
		private final String id;
		private final Component name;
		private final PaperAction edit;
		private final GlyphButton reset;
		private int hoverX;
		private int hoverY;
		private int hoverWidth;
		private boolean nameCut;

		ElementRow(HudSpec spec) {
			this.id = spec.id();
			this.name = HudLayoutText.name(spec);
			Component editText = Component.translatable(TEXT + "edit");
			this.edit = new PaperAction(0, 0, Math.max(44, host.font().width(editText) + 16), PaperUi.CONTROL_HEIGHT, editText,
					button -> host.edit(id));
			this.reset = new GlyphButton(Glyph.RESET, Component.translatable(TEXT + "reset"), PaperUi.INK_SOFT, () -> host.resetOne(id));
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			Font font = host.font();
			HudPlacement entry = HudLayout.entry(id);
			int rowRight = left + width - 4;
			if (hovering) {
				graphics.fill(left - 2, top - 1, rowRight + 2, top + PaperUi.ROW_HEIGHT - 1, PaperUi.HOVER);
			}
			int resetX = rowRight - 14;
			reset.active = entry != null;
			reset.setPosition(resetX, top + 2);
			reset.render(graphics, mouseX, mouseY, partialTick);
			int editX = resetX - 3 - edit.getWidth();
			edit.active = host.canEdit();
			edit.setPosition(editX, top);
			edit.render(graphics, mouseX, mouseY, partialTick);

			int textX = left + 3;
			String percent = entry != null && Math.round(entry.scale * 100) != 100 ? Math.round(entry.scale * 100) + "%" : null;
			int markWidth = entry == null ? 0 : 4 + MARK + (percent != null ? 3 + font.width(percent) : 0);
			int textRight = editX - 6;
			String full = name.getString();
			String shown = PaperUi.oneLine(font, full, textRight - textX - markWidth);
			nameCut = !shown.equals(full);
			int textY = top + (PaperUi.CONTROL_HEIGHT - 8) / 2;
			PaperUi.text(graphics, font, Component.literal(shown), textX, textY, PaperUi.INK);
			if (entry != null) {
				int markX = textX + font.width(shown) + 4;
				graphics.fill(markX, textY + 2, markX + MARK, textY + 2 + MARK, PaperUi.ACCENT);
				if (percent != null) {
					PaperUi.text(graphics, font, Component.literal(percent), markX + MARK + 3, textY, PaperUi.INK_SOFT);
				}
			}
			hoverX = textX;
			hoverY = top - 1;
			hoverWidth = textRight - textX;
			if (reset.isHovered() && reset.active) {
				host.showTooltip(List.of(reset.getMessage()));
			}
		}

		@Override
		void offerHoverTip(HoverTip tip, int mouseX, int mouseY, int listTop, int listBottom) {
			int top = Math.max(hoverY, listTop);
			int bottom = Math.min(hoverY + PaperUi.ROW_HEIGHT, listBottom);
			if (hoverWidth <= 0 || bottom <= top) {
				return;
			}
			boolean cut = nameCut;
			tip.offer(id, hoverX, top, hoverWidth, bottom - top, mouseX, mouseY, () -> host.hoverLines(id, cut));
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.<AbstractWidget>of(edit, reset);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.<AbstractWidget>of(edit, reset);
		}
	}

	/** A quiet line where the search found nothing. */
	final class MessageRow extends Row {
		private final Component message;

		MessageRow(Component message) {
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
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}
}
