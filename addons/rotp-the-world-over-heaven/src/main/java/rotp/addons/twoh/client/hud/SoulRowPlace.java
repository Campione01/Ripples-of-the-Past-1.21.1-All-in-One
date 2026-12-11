package rotp.addons.twoh.client.hud;

import java.util.List;

/**
 * The soul row as drawn this frame: where, and what. The core decides an element's hover and hangs its tooltip on the
 * element's own place, but an energy bar of the core's moves the row below it ({@link SoulRowLayout}). A vampire's blood
 * bar is always at (81, 28), so the row lay at y 43 while the hover still answered at y 28, over the bar: the count, the
 * corpse and the marks-off sign showed no tooltip with the chat open (US-D26 again). The HUD draws, hovers and hangs
 * the tooltip from this one place. Pure.
 */
public record SoulRowPlace(int x, int y, SoulRowMeasure row) {
    /** The row of an element at ({@code ownX}, {@code ownY}), moved below the core's energy bar when one is in its way. */
    public static SoulRowPlace of(int ownX, int ownY, SoulRowMeasure row, List<SoulRowLayout.Element> core) {
        int drawnY = SoulRowLayout.rowY(new SoulRowLayout.Box(ownX, ownY, row.width(), SoulRowMeasure.HEIGHT), core);
        return new SoulRowPlace(ownX, drawnY, row);
    }

    /** HudElement.render's own test for a hover, on the place the row is drawn. */
    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseY >= y && mouseX < x + row.width() && mouseY < y + SoulRowMeasure.HEIGHT;
    }

    /** What the cursor is over in the row drawn here. */
    public SoulRowMeasure.Hit hitAt(double mouseX, double mouseY) {
        return row.hitAt(mouseX - x, mouseY - y);
    }
}
