package rotp.addons.twoh.client.hud;

/**
 * The soul row as drawn this frame, in the element's own coordinates: where, and what. The HUD draws, hovers and hangs
 * the tooltip from this one place. Pure.
 */
public record SoulRowPlace(int x, int y, SoulRowMeasure row) {
    /** HudElement.render's own test for a hover, on the place the row is drawn. */
    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseY >= y && mouseX < x + row.width() && mouseY < y + SoulRowMeasure.HEIGHT;
    }

    /** What the cursor is over in the row drawn here. */
    public SoulRowMeasure.Hit hitAt(double mouseX, double mouseY) {
        return row.hitAt(mouseX - x, mouseY - y);
    }
}
