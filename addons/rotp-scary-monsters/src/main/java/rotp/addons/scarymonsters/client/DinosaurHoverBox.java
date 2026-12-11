package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import rotp.addons.scarymonsters.client.DinosaurPanelRules.Hover;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.config.client.screen.PaperKit;

/**
 * Dinosaur Orders' hover box ({@link Hover}): see-through paper, a one-pixel edge, ink, at most 160 wide, over the
 * whole screen, no sound. While drawing, the button under the pointer is offered; the screen draws the box last.
 */
final class DinosaurHoverBox {
    private static final float ON_TOP = 400F;
    private final Hover timer = new Hover();
    @Nullable private AbstractWidget offered;
    @Nullable private Component text;

    void offer(AbstractWidget button, Component says, int mouseX, int mouseY) {
        if (button.visible && mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight()) {
            offered = button;
            text = says;
        }
    }

    void cancel() {
        timer.cancel();
    }

    void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        AbstractWidget button = offered;
        Component says = text;
        offered = null;
        text = null;
        if (!timer.step(button, Util.getMillis()) || says == null) return;
        List<FormattedCharSequence> lines = new ArrayList<>(CjkText.split(font, says, Hover.TEXT_WIDTH));
        if (lines.isEmpty()) return;
        int widest = 0;
        for (FormattedCharSequence line : lines) widest = Math.max(widest, font.width(line));
        int width = Hover.boxWidth(widest);
        int height = Hover.boxHeight(lines.size());
        int x = Hover.place(mouseX, width, graphics.guiWidth());
        int y = Hover.place(mouseY, height, graphics.guiHeight());
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, ON_TOP);
        graphics.fill(x, y, x + width, y + height, Hover.background(PaperKit.PAPER));
        graphics.renderOutline(x, y, width, height, 0xFF000000 | PaperKit.LINE);
        int textY = y + Hover.BORDER + Hover.PADDING;
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, x + Hover.BORDER + Hover.PADDING, textY, PaperKit.INK, false);
            textY += Hover.LINE_HEIGHT;
        }
        graphics.pose().popPose();
    }
}
