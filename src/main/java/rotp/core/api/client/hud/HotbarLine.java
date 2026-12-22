package rotp.core.api.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.client.ui.utils.GuiSprites;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The line over the hotbar that says what is chosen, as vanilla names the item in hand: the name, what it is for, its price,
 * in the game's own letters with nothing behind them. Client only, on the render thread. A line is made once for its facts
 * and kept while they stay ({@link #of(SelectionWheelRing.Entry, HotbarLine)}); it lays itself out when it is first drawn.
 */
public final class HotbarLine {
	private static final int NAME_COLOR = 0xFFFFFF;
	/** The name of something that goes away again. */
	private static final int TIMED_NAME_COLOR = 0xF5ECCE;
	private static final int DETAIL_COLOR = 0xFFFFFF;
	private static final int DETAIL_ALPHA = 205;
	private static final int PRICE_COLOR = 0x9AE8F0;
	private static final int PRICE_SHORT_COLOR = 0xFF7272;
	private static final int OPAQUE = 255;
	/** Between two parts of the line, and between the price's icon and its number. */
	private static final int PART_GAP = 8;
	private static final int PRICE_ICON_GAP = 2;
	private static final int ROW_STEP = 10;
	private static final int SCREEN_MARGIN = 4;
	/** Gui#renderSelectedItemName: 59 over the screen's foot or over the taller column, 14 lower with no hearts. */
	private static final int ITEM_NAME_RISE = 59;
	private static final int NO_HEARTS_DROP = 14;
	private static final int OVER_ITEM_NAME = 3;
	private static final int ITEM_NAME_HIDDEN_MILLIS = 250;
	/** The font draws an alpha under this as opaque. */
	private static final int LEAST_FONT_ALPHA = 4;

	private static long itemNameHiddenUntilMillis;

	private final Component name;
	private final List<Component> details;
	@Nullable private final SelectionWheelRing.Price price;
	private final boolean timed;

	private List<Row> rows = List.of();
	private int laidOutForWidth = -1;

	/** A part from {@code x} right of its row's left; no text: the price's icon. */
	private record Part(int x, @Nullable FormattedCharSequence text, int color, int alpha) {}

	private record Row(List<Part> parts, int width) {}

	/**
	 * @param name    white, or in the colour it has itself
	 * @param details what follows it, a little paler: the target, a reason; empty for nothing
	 * @param price   last, null for none; its number is red when the player cannot pay it
	 * @param timed   whether what it names goes away again: its name is a warmer white
	 */
	public HotbarLine(Component name, List<Component> details, @Nullable SelectionWheelRing.Price price, boolean timed) {
		this.name = name;
		this.details = List.copyOf(details);
		this.price = price;
		this.timed = timed;
	}

	/**
	 * The line of a ring's or a strip's entry: its name, the reason it is locked or else its lines, its price.
	 *
	 * @param shown the line shown until now, null for none; given back when it says the same
	 * @return null for a place without a name
	 */
	@Nullable
	public static HotbarLine of(SelectionWheelRing.Entry entry, @Nullable HotbarLine shown) {
		if (entry.name() == null) {
			return null;
		}
		return of(entry.name(), entry.lockedReason() != null ? List.of(entry.lockedReason()) : entry.lines(), entry.price(),
				entry.timeLeft() != SelectionWheelRing.Entry.NO_TIME_LIMIT, shown);
	}

	/**
	 * The line for these facts, as the constructor takes them.
	 *
	 * @param shown the line shown until now, null for none; given back when it says the same
	 */
	public static HotbarLine of(Component name, List<Component> details, @Nullable SelectionWheelRing.Price price, boolean timed,
			@Nullable HotbarLine shown) {
		if (shown != null && shown.timed == timed && shown.name.equals(name) && shown.details.equals(details)
				&& Objects.equals(shown.price, price)) {
			return shown;
		}
		return new HotbarLine(name, details, price, timed);
	}

	/**
	 * Draws the line over the hotbar, where vanilla names the item in hand and as far out of the way of the rows of hearts and
	 * armour, and keeps vanilla's own name away meanwhile. On a screen, or in a HUD layer after vanilla's status rows.
	 */
	public void drawOverHotbar(GuiGraphics guiGraphics, float alpha) {
		draw(guiGraphics, guiGraphics.guiWidth() / 2, overHotbarY(guiGraphics.guiHeight()), alpha);
		hideItemName();
	}

	/**
	 * Draws the line with its middle at {@code centreX} and its letters' top at {@code y}. One too wide for the screen takes a
	 * second row over it for its name.
	 *
	 * @param alpha 0 to 1, for a fade
	 */
	public void draw(GuiGraphics guiGraphics, int centreX, int y, float alpha) {
		int drawnAlpha = (int) (OPAQUE * Mth.clamp(alpha, 0.0F, 1.0F));
		if (drawnAlpha < LEAST_FONT_ALPHA) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		if (laidOutForWidth != guiGraphics.guiWidth()) {
			laidOutForWidth = guiGraphics.guiWidth();
			rows = layOut(font, laidOutForWidth - 2 * SCREEN_MARGIN);
		}
		int backdrop = mc.options.getBackgroundColor(0.0F);
		for (int i = 0; i < rows.size(); i++) {
			Row row = rows.get(i);
			int left = centreX - row.width() / 2;
			int top = y - (rows.size() - 1 - i) * ROW_STEP;
			if (backdrop != 0) {
				// vanilla's own backdrop, for a player who asked for one behind every text
				guiGraphics.fill(left - 2, top - 2, left + row.width() + 2, top + font.lineHeight + 2,
						ARGB32.multiply(backdrop, ARGB32.color(drawnAlpha, NAME_COLOR)));
			}
			for (Part part : row.parts()) {
				int color = ARGB32.color(Math.max(LEAST_FONT_ALPHA, drawnAlpha * part.alpha() / OPAQUE), part.color());
				if (part.text() != null) {
					guiGraphics.drawString(font, part.text(), left + part.x(), top, color, true);
				}
				else {
					GuiSprites.draw(guiGraphics.pose(), price.icon(), left + part.x(), top - 1, SelectionWheelRing.Price.ICON_SIZE,
							SelectionWheelRing.Price.ICON_SIZE, color);
				}
			}
		}
	}

	private List<Row> layOut(Font font, int room) {
		List<Part> parts = new ArrayList<>();
		int nameWidth = add(parts, font, 0, name, timed ? TIMED_NAME_COLOR : NAME_COLOR, OPAQUE);
		int width = addRest(parts, font, nameWidth + PART_GAP);
		if (parts.size() == 1) {
			return List.of(new Row(parts, nameWidth));
		}
		if (width <= room) {
			return List.of(new Row(parts, width));
		}
		List<Part> rest = new ArrayList<>();
		int restWidth = addRest(rest, font, 0);
		return List.of(new Row(List.of(parts.get(0)), nameWidth), new Row(rest, restWidth));
	}

	/** Adds the details and the price from {@code x} on; gives where they end. */
	private int addRest(List<Part> parts, Font font, int x) {
		int end = x;
		for (Component detail : details) {
			end = add(parts, font, x, detail, DETAIL_COLOR, DETAIL_ALPHA);
			x = end + PART_GAP;
		}
		if (price != null) {
			parts.add(new Part(x, null, NAME_COLOR, OPAQUE));
			end = add(parts, font, x + SelectionWheelRing.Price.ICON_SIZE + PRICE_ICON_GAP, price.amount(),
					price.affordable() ? PRICE_COLOR : PRICE_SHORT_COLOR, OPAQUE);
		}
		return end;
	}

	private static int add(List<Part> parts, Font font, int x, Component text, int color, int alpha) {
		parts.add(new Part(x, text.getVisualOrderText(), color, alpha));
		return x + font.width(text);
	}

	/** The top of the line's letters in this frame on a screen this high. */
	public static int overHotbarY(int screenHeight) {
		Minecraft mc = Minecraft.getInstance();
		return overHotbarY(screenHeight, mc.gui.leftHeight, mc.gui.rightHeight, mc.gameMode == null || mc.gameMode.canHurtPlayer());
	}

	static int overHotbarY(int screenHeight, int leftHeight, int rightHeight, boolean hearts) {
		return screenHeight - Math.max(Math.max(leftHeight, rightHeight), ITEM_NAME_RISE) - OVER_ITEM_NAME + (hearts ? 0 : NO_HEARTS_DROP);
	}

	/** Keeps vanilla's name of the item in hand away for the next frames; call it in every frame while something stands there. */
	public static void hideItemName() {
		itemNameHiddenUntilMillis = Util.getMillis() + ITEM_NAME_HIDDEN_MILLIS;
	}

	/** Whether vanilla's name of the item in hand is kept away now. For the core. */
	public static boolean hidesItemName() {
		return Util.getMillis() < itemNameHiddenUntilMillis;
	}
}
