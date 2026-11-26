package rotp.core.config.client.screen;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.config.editor.ConfigEntry;

/** The settings screen's paper for the JoJo menu's other pages: its colours, window, glyphs, list and button. */
public final class PaperKit {
	public static final int PAPER_LIGHT = PaperUi.PAPER_LIGHT;
	public static final int PAPER = PaperUi.PAPER;
	public static final int PANEL = PaperUi.PANEL;
	public static final int LINE = PaperUi.LINE;
	public static final int LINE_SOFT = PaperUi.LINE_SOFT;
	public static final int INK = PaperUi.INK;
	public static final int INK_SOFT = PaperUi.INK_SOFT;
	public static final int INK_FAINT = PaperUi.INK_FAINT;
	public static final int HOVER = PaperUi.HOVER;
	public static final int ACCENT = PaperUi.ACCENT;
	public static final int ACCENT_FILL = PaperUi.ACCENT_FILL;
	public static final int ON = PaperUi.ON;
	public static final int ERROR = PaperUi.ERROR;
	public static final int PENDING = PaperUi.PENDING;
	public static final int CONTROL_HEIGHT = PaperUi.CONTROL_HEIGHT;
	public static final ResourceLocation WINDOW = PaperUi.WINDOW;
	/** How wide {@link #scrollBar} is drawn. */
	public static final int SCROLL_BAR_WIDTH = PaperUi.SCROLL_BAR_WIDTH;
	/** The side of {@link #slotFrame}. */
	public static final int SLOT_FRAME = PaperUi.SLOT_FRAME;
	/** The side of {@link #tickBox}. */
	public static final int TICK_BOX = PaperUi.TICK_BOX;

	/** How a paper button looks: raised to be pressed, sunken for the one chosen, only an outline when it cannot be pressed. */
	public enum Press {
		RAISED, SUNKEN, OUTLINE;

		private PaperUi.Press own() {
			return PaperUi.Press.valueOf(name());
		}
	}

	public enum Glyph {
		RESET, SYNC, RESTART, LOCK, CHECK, CHEVRON_RIGHT, CHEVRON_DOWN, ARROW, PLUS, MINUS, WARNING;

		private PaperUi.Glyph own() {
			return PaperUi.Glyph.valueOf(name());
		}
	}

	private PaperKit() {}

	public static void glyph(GuiGraphics graphics, Glyph glyph, int x, int y, int color) {
		PaperUi.glyph(graphics, glyph.own(), x, y, color);
	}

	public static void text(GuiGraphics graphics, Font font, Component text, int x, int y, int color) {
		PaperUi.text(graphics, font, text, x, y, color);
	}

	public static void text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color) {
		PaperUi.text(graphics, font, text, x, y, color);
	}

	public static String oneLine(Font font, String text, int width) {
		return PaperUi.oneLine(font, text, width);
	}

	public static List<FormattedCharSequence> fit(Font font, String text, int width, int maxLines) {
		return PaperUi.fit(font, text, width, maxLines);
	}

	/**
	 * The paper lists' scroll bar ({@link #SCROLL_BAR_WIDTH} wide): the Stand skills page's paper strip as the thumb, over a
	 * light gutter; {@code hot} (under the mouse, or held) greys the strip inside. {@code track} is the bar's height.
	 */
	public static void scrollBar(GuiGraphics graphics, int x, int top, int track, int thumbY, int thumb, boolean hot) {
		PaperUi.scrollBar(graphics, x, top, track, thumbY, thumb, hot);
	}

	/** The paper's shade at the top edge of a list scrolled down ({@code above}) and at the bottom of one with more below. */
	public static void scrollShadows(GuiGraphics graphics, int left, int top, int right, int bottom, boolean above, boolean below) {
		PaperUi.scrollShadows(graphics, left, top, right, bottom, above, below);
	}

	/** ROTP's grey slot frame, {@link #SLOT_FRAME} square, for a row's head icon (draw the icon 16 at x + 2, y + 2). */
	public static void slotFrame(GuiGraphics graphics, int x, int y) {
		PaperUi.slotFrame(graphics, x, y);
	}

	/** A paper button's face in one of its looks ({@code hot}: under the mouse, for a raised one). */
	public static void pressable(GuiGraphics graphics, int x, int y, int width, int height, Press press, boolean hot) {
		PaperUi.pressable(graphics, x, y, width, height, press.own(), hot);
	}

	/** A tick box ({@link #TICK_BOX} square) in the paper buttons' look: sunken with the ink check when ticked. */
	public static void tickBox(GuiGraphics graphics, int x, int y, boolean ticked, boolean active, boolean hot) {
		PaperUi.tickBox(graphics, x, y, ticked, active, hot);
	}

	/** A list on paper, as the settings screen's. */
	public abstract static class PaperListBase<E extends ContainerObjectSelectionList.Entry<E>> extends PaperList<E> {
		protected PaperListBase(Minecraft minecraft, int x, int y, int width, int height, int rowHeight) {
			super(minecraft, x, y, width, height, rowHeight);
		}
	}

	/** The settings screen's paper button: only an outline while it cannot be pressed. */
	public static class Action extends ConfigControls.PaperAction {
		public Action(int x, int y, int width, int height, Component message, Runnable press) {
			super(x, y, width, height, message, button -> press.run());
		}
	}

	/** The settings screen's text box for words; {@link #place} sets the box it is drawn in. */
	public static class Field extends ConfigControls.PaperField {
		public Field(Font font, Component name) {
			super(font, name, ConfigEntry.Kind.STRING);
		}
	}
}
