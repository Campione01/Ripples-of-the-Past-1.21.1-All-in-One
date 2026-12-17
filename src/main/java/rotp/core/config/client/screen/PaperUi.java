package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.fml.ModList;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigUnits;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;

/** The paper window's colours, glyphs and text fitting, shared by the settings screen and its dialogs. */
final class PaperUi {
	static final int PAPER_LIGHT = 0xFFF8F9FA;
	// the window sprite's own fill, for what is drawn over the list and must look like the page
	static final int PAPER = 0xFFEEF0F2;
	static final int PANEL = 0xFFD1D6E0;
	static final int LINE = 0xFF989EAB;
	static final int LINE_SOFT = 0xFFC7CAD4;
	static final int INK = 0xFF202020;
	static final int INK_SOFT = 0xFF565C6B;
	static final int INK_FAINT = 0xFF8C92A0;
	static final int HOVER = 0x12000000;
	static final int ACCENT = 0xFF6A4CC4;
	static final int ACCENT_FILL = 0xFFBFB4E8;
	static final int ON = 0xFF3C9A55;
	static final int ERROR = 0xFFC2302B;
	static final int PENDING = 0xFFB97C12;
	static final int ROW_HEIGHT = 22;
	static final int CONTROL_HEIGHT = 18;

	static final ResourceLocation WINDOW = JojoMod.resLoc("jojo_ripples/paper_style/window");
	private static final ResourceLocation GLYPHS = JojoMod.resLoc("textures/gui/settings/glyphs.png");
	private static final int GLYPH_CELL = 9;

	enum Glyph {
		RESET(0, 0), SYNC(1, 0), RESTART(2, 0), LOCK(3, 0), CHECK(4, 0), CHEVRON_RIGHT(5, 0), CHEVRON_DOWN(6, 0), ARROW(7, 0),
		PLUS(0, 1), MINUS(1, 1), WARNING(2, 1);

		final int column;
		final int row;

		Glyph(int column, int row) {
			this.column = column;
			this.row = row;
		}
	}

	// the Stand skills page's paper strip (stand_skills.png 243,58, 5 x 162): a black edge round paper, caps of 2
	private static final ResourceLocation SKILLS_PAGE = JojoMod.resLoc("textures/gui/paper_style/stand_skills.png");
	static final int SCROLL_BAR_WIDTH = 5;
	private static final ResourceLocation SHADOW_TOP = JojoMod.resLoc("textures/gui/paper_style/empty_scroll1.png");
	private static final ResourceLocation SHADOW_BOTTOM = JojoMod.resLoc("textures/gui/paper_style/empty_scroll2.png");
	private static final int SHADOW_HEIGHT = 9;
	// lifeform_choose.png: the grey frame of 24 at 0,0; its four corners of 10 make the frame of 20
	private static final ResourceLocation SLOT_FRAMES = JojoMod.resLoc("textures/gui/lifeform_choose.png");
	static final int SLOT_FRAME = 20;
	static final int TICK_BOX = 11;

	/** How a paper button looks: raised to be pressed, sunken for the one chosen, only an outline when it cannot be pressed. */
	enum Press { RAISED, SUNKEN, OUTLINE }

	private PaperUi() {}

	/** A thumb of the paper strip over a light gutter three pixels wide, the strip grey inside under the mouse. */
	static void scrollBar(GuiGraphics graphics, int x, int top, int track, int thumbY, int thumb, boolean hot) {
		graphics.fill(x + 1, top, x + SCROLL_BAR_WIDTH - 1, top + track, PANEL);
		RenderSystem.enableBlend();
		int middle = Math.max(0, thumb - 4);
		graphics.blit(SKILLS_PAGE, x, thumbY, 243, 58, SCROLL_BAR_WIDTH, 2);
		graphics.blit(SKILLS_PAGE, x, thumbY + 2, SCROLL_BAR_WIDTH, middle, 243, 60, SCROLL_BAR_WIDTH, 1, 256, 256);
		graphics.blit(SKILLS_PAGE, x, thumbY + 2 + middle, 243, 218, SCROLL_BAR_WIDTH, 2);
		if (hot && thumb > 2) {
			graphics.fill(x + 1, thumbY + 1, x + SCROLL_BAR_WIDTH - 1, thumbY + thumb - 1, LINE_SOFT);
		}
	}

	/** The paper's own shade at a list's edge where more of it is scrolled out: above, below, or both. */
	static void scrollShadows(GuiGraphics graphics, int left, int top, int right, int bottom, boolean above, boolean below) {
		RenderSystem.enableBlend();
		int width = right - left;
		if (above) {
			graphics.blit(SHADOW_TOP, left, top, width, SHADOW_HEIGHT, 0, 0, 230, SHADOW_HEIGHT, 256, 256);
		}
		if (below) {
			// the second strip upside down: v runs from its bottom row to its top
			graphics.blit(SHADOW_BOTTOM, left, bottom - SHADOW_HEIGHT, width, SHADOW_HEIGHT, 0, SHADOW_HEIGHT, 230, -SHADOW_HEIGHT, 256, 256);
		}
	}

	/** ROTP's grey slot frame, 20 square, for a row's head icon (drawn 16 at x + 2, y + 2). */
	static void slotFrame(GuiGraphics graphics, int x, int y) {
		RenderSystem.enableBlend();
		graphics.blit(SLOT_FRAMES, x, y, 0, 0, 10, 10, 128, 128);
		graphics.blit(SLOT_FRAMES, x + 10, y, 14, 0, 10, 10, 128, 128);
		graphics.blit(SLOT_FRAMES, x, y + 10, 0, 14, 10, 10, 128, 128);
		graphics.blit(SLOT_FRAMES, x + 10, y + 10, 14, 14, 10, 10, 128, 128);
	}

	static void pressable(GuiGraphics graphics, int x, int y, int width, int height, Press press, boolean hot) {
		switch (press) {
			case RAISED -> graphics.blitSprite(hot ? rotp.core.client.ui.screen_jojomenu.PaperButton.ENABLED_FOCUSED
					: rotp.core.client.ui.screen_jojomenu.PaperButton.ENABLED, x, y, width, height);
			case SUNKEN -> graphics.blitSprite(rotp.core.client.ui.screen_jojomenu.PaperButton.DISABLED, x, y, width, height);
			case OUTLINE -> graphics.renderOutline(x, y, width, height, LINE_SOFT);
		}
	}

	/** A tick box in the paper buttons' look: raised, sunken with the ink check once ticked, an outline while it cannot change. */
	static void tickBox(GuiGraphics graphics, int x, int y, boolean ticked, boolean active, boolean hot) {
		pressable(graphics, x, y, TICK_BOX, TICK_BOX, !active ? Press.OUTLINE : ticked ? Press.SUNKEN : Press.RAISED, hot);
		if (ticked) {
			glyph(graphics, Glyph.CHECK, x + 1, y + 1, active ? INK : INK_FAINT);
		}
	}

	static void glyph(GuiGraphics graphics, Glyph glyph, int x, int y, int color) {
		RenderSystem.enableBlend();
		graphics.setColor(FastColor.ARGB32.red(color) / 255F, FastColor.ARGB32.green(color) / 255F,
				FastColor.ARGB32.blue(color) / 255F, FastColor.ARGB32.alpha(color) / 255F);
		graphics.blit(GLYPHS, x, y, glyph.column * GLYPH_CELL, glyph.row * GLYPH_CELL, GLYPH_CELL, GLYPH_CELL, 72, 72);
		graphics.setColor(1F, 1F, 1F, 1F);
	}

	static void text(GuiGraphics graphics, Font font, Component text, int x, int y, int color) {
		graphics.drawString(font, text, x, y, color, false);
	}

	static void text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color) {
		graphics.drawString(font, text, x, y, color, false);
	}

	/**
	 * Up to {@code maxLines} lines that fit, broken where {@link CjkText} breaks Chinese text: a label that needs more ends its
	 * last line in dots, and the row's tooltip has the whole of it.
	 */
	static List<FormattedCharSequence> fit(Font font, String text, int width, int maxLines) {
		List<String> lines = CjkText.split(font, FormattedText.of(text), Math.max(8, width)).stream().map(PaperUi::plain).toList();
		List<FormattedCharSequence> fitted = new ArrayList<>();
		for (int i = 0; i < lines.size() && i < maxLines; i++) {
			String line = lines.get(i);
			if (i == maxLines - 1 && lines.size() > maxLines) {
				String rest = String.join("", lines.subList(i, lines.size()));
				line = font.plainSubstrByWidth(rest, Math.max(8, width - font.width("..."))).stripTrailing() + "...";
			}
			fitted.add(Component.literal(line).getVisualOrderText());
		}
		return fitted;
	}

	private static String plain(FormattedCharSequence line) {
		StringBuilder text = new StringBuilder();
		line.accept((index, style, codePoint) -> {
			text.appendCodePoint(codePoint);
			return true;
		});
		return text.toString();
	}

	static String oneLine(Font font, String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		return font.plainSubstrByWidth(text, Math.max(8, width - font.width("..."))).stripTrailing() + "...";
	}

	/** A Stand block's icon at 14 pixels; the room it takes before the name, 0 for a block that is not a Stand's. */
	static int standIcon(GuiGraphics graphics, @Nullable StandViews.View stand, int x, int y) {
		if (stand == null) {
			return 0;
		}
		if (stand.icon() != null) {
			RenderSystem.enableBlend();
			stand.icon().render(graphics.pose(), x, y, 14, 14, BlitFloat.NO_TINT);
		}
		return 17;
	}

	/** A Stand block's part, as the part's icon ending at {@code right}; the width it took. */
	static int partTag(GuiGraphics graphics, Font font, @Nullable StandViews.View stand, int right, int y) {
		if (stand == null || stand.partIcon() == null) {
			return 0;
		}
		int width = font.width(stand.partIcon());
		graphics.drawString(font, stand.partIcon(), right - width, y - 1, 0xFFFFFFFF, false);
		return width;
	}

	static Component label(ConfigEntry entry) {
		String key = ConfigWidgetRules.labelKey(entry);
		Language language = Language.getInstance();
		if (!language.has(key)) {
			return Component.literal(ConfigWidgetRules.fallbackName(entry.key()));
		}
		return Component.literal(ConfigWidgetRules.labelWithoutValue(language.getOrDefault(key)));
	}

	static Component optionText(ConfigEntry entry, String choice) {
		// a file of the player's own goes by its own name
		if (ConfigWidgetRules.isFileChoice(entry, choice)) {
			return Component.literal(choice);
		}
		String fallback = ConfigWidgetRules.isAddon(entry) ? ConfigWidgetRules.fallbackChoice(choice) : ConfigWidgetRules.fallbackName(choice);
		return Component.translatableWithFallback(ConfigWidgetRules.optionKey(entry, choice), fallback);
	}

	/** An add-on's name in the list: its config page's title if it has one, else what the mod list calls it. */
	static String blockName(String modId) {
		Language language = Language.getInstance();
		String title = modId + ".configuration.title";
		if (language.has(title)) {
			return ConfigWidgetRules.blockName(language.getOrDefault(title));
		}
		return ModList.get().getModContainerById(modId)
				.map(container -> ConfigWidgetRules.blockNameFromDisplayName(container.getModInfo().getDisplayName()))
				.orElseGet(() -> ConfigWidgetRules.fallbackName(modId));
	}

	/** A group of an add-on, by the same text as its page in the mod list; a nested one names its whole path. */
	static String groupName(String modId, String path) {
		List<String> names = new ArrayList<>();
		for (String segment : path.split("\\.")) {
			names.add(Language.getInstance().getOrDefault(modId + ".configuration." + segment, ConfigWidgetRules.fallbackName(segment)));
		}
		return String.join(" / ", names);
	}

	static Component valueText(ConfigEntry entry, JsonElement value) {
		if (ConfigNoLimit.reads(entry, value)) {
			return Component.translatableWithFallback(ConfigNoLimit.TEXT, "No limit");
		}
		return switch (entry.kind()) {
			case BOOLEAN -> Component.translatable(value.getAsBoolean() ? "options.on" : "options.off");
			case INTEGER, DECIMAL -> Component.literal(withUnit(entry, ConfigWidgetRules.valueNumber(entry, value)));
			case ENUM -> optionText(entry, ConfigWidgetRules.shownChoice(entry, value));
			case STRING -> entry.choices().isEmpty() ? Component.literal(value.getAsString())
					: optionText(entry, ConfigWidgetRules.shownChoice(entry, value));
			case LIST -> Component.literal(listText(entry, value));
		};
	}

	private static String listText(ConfigEntry entry, JsonElement value) {
		if (!value.isJsonArray()) {
			return "";
		}
		List<String> items = new ArrayList<>();
		if (entry.listChoices() != null) {
			// a checklist's items by the names its card shows; one the server no longer offers by its id
			for (JsonElement item : value.getAsJsonArray()) {
				String id = item.getAsString();
				items.add(entry.listChoices().stream().filter(choice -> choice.id().equals(id)).findFirst()
						.map(choice -> ConfigChecklistScreen.shownName(choice.translationKey(), choice.name()))
						.orElse(id));
			}
			return String.join(", ", items);
		}
		for (JsonElement item : value.getAsJsonArray()) {
			boolean number = entry.elementKind() == ConfigEntry.Kind.INTEGER || entry.elementKind() == ConfigEntry.Kind.DECIMAL;
			items.add(number ? withUnit(entry, ConfigWidgetRules.fieldNumber(entry, entry.elementKind(), item)) : item.getAsString());
		}
		return String.join(", ", items);
	}

	/** A number with its unit's word as the language writes it ("1.5 s", "1.5 秒"); a number of no unit as it is. */
	static String withUnit(ConfigEntry entry, String number) {
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		String key = ConfigUnits.textKey(unit);
		return key == null ? number : Component.translatableWithFallback(key, ConfigUnits.fallback(unit), number).getString();
	}

	/** The unit's word alone, after a text box: "s", "/s"; empty for none. */
	static String unitWord(ConfigEntry entry) {
		return ConfigUnits.of(entry) == ConfigUnits.Unit.NONE ? "" : withUnit(entry, "").trim();
	}
}
