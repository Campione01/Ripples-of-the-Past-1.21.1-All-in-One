package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.OptionalText;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * One screen's hover window (ui-text TEXT-RULES): each frame the screen names the small lines that have more to say
 * ({@link #zone}), the last one under the pointer wins, and {@link #end} draws its window over everything once the
 * pointer has stayed there {@link HoverClock#DELAY_MS}. A zone outside the clip a list draws in does not count, nor
 * does a line without words ({@link OptionalText}).
 */
public final class PageHover {
    private final HoverClock clock = new HoverClock();
    private int mouseX;
    private int mouseY;
    @Nullable
    private List<Component> lines;
    @Nullable
    private String key;

    public void begin(int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        lines = null;
        key = null;
    }

    public void zone(GuiGraphics g, int x, int y, int w, int h, Component... text) {
        zone(g, x, y, w, h, java.util.Arrays.asList(text));
    }

    public void zone(GuiGraphics g, int x, int y, int w, int h, List<? extends Component> text) {
        if (mouseX < x || mouseY < y || mouseX >= x + w || mouseY >= y + h
                || !g.containsPointInScissor(mouseX, mouseY)) {
            return;
        }
        // the place and the first line: a live number further down must not restart the wait
        take(x + "," + y + "," + w + "," + h, text);
    }

    /**
     * A place that shows {@code name} itself. Its window says the name again over the rest, and opens for the name
     * alone only where the place shows it {@code cut}.
     */
    public void named(GuiGraphics g, int x, int y, int w, int h, Component name, boolean cut, Component... rest) {
        List<Component> text = OptionalText.said(java.util.Arrays.asList(rest));
        if (cut || !text.isEmpty()) {
            text.add(0, name);
            zone(g, x, y, w, h, text);
        }
    }

    /** A place under the pointer the screen tells apart itself (a wheel's sector), named by {@code id}. */
    public void here(String id, List<? extends Component> text) {
        take(id, text);
    }

    private void take(String place, List<? extends Component> text) {
        List<Component> kept = OptionalText.said(text);
        if (!kept.isEmpty()) {
            lines = kept;
            key = place + "|" + kept.get(0).getString();
        }
    }

    public void end(GuiGraphics g, int screenW, int screenH) {
        end(g, screenW, screenH, false);
    }

    /** {@code left}: the window opens left of the pointer (the wheel, whose own tooltip is on the right). */
    public void end(GuiGraphics g, int screenW, int screenH, boolean left) {
        if (clock.frame(key, Util.getMillis()) && lines != null) {
            PageDraw.hoverWindow(g, lines, mouseX, mouseY, screenW, screenH, left);
        }
    }

    public void cancel() {
        clock.cancel(Util.getMillis());
    }

    public void reset() {
        clock.reset();
    }
}
