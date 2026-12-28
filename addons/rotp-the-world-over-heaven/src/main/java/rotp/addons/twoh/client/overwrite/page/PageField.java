package rotp.addons.twoh.client.overwrite.page;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.OptionalText;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * A text box in vanilla's look (R775, as the Gold Experience picker's search): the text field sprite drawn whole, lit
 * while typing, and vanilla's field without its border inside it, light text with a shadow, the hint in dark grey. A
 * search box has the core's small cross at its end while it holds text, which empties it. Placed every frame with
 * {@link #place}.
 */
public final class PageField extends EditBox {
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    private static final int PAD_X = 4;
    /** Where a search box's cross starts, from the box's right edge: 8 px and a 4 px gap after it. */
    private static final int CLEAR_ROOM = 12;

    private final Font font;
    private final boolean clearable;
    @Nullable
    private Component hint;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;

    private PageField(Font font, Component name, boolean clearable) {
        super(font, 0, 0, 72, 9, name);
        this.font = font;
        this.clearable = clearable;
        setBordered(false);
        setMaxLength(256);
    }

    /** A box for a value: a name, an amount, a coordinate. */
    public static PageField value(Font font, Component name) {
        return new PageField(font, name, false);
    }

    /** A search box, with the cross that empties it. */
    public static PageField search(Font font, Component name) {
        return new PageField(font, name, true);
    }

    /** The whole box at x, y, w x h; the text inside it, clear of the cross on a search box. */
    public void place(int x, int y, int w, int h) {
        boxX = x;
        boxY = y;
        boxW = w;
        boxH = h;
        setPosition(x + PAD_X, y + (h - 8) / 2);
        int inner = w - PAD_X - (clearable ? CLEAR_ROOM + 2 : PAD_X);
        if (inner != getWidth()) {
            setWidth(inner);
            // a text set while the box was narrower stays scrolled to its end
            if (!isFocused()) {
                moveCursorToStart(false);
            }
        }
    }

    public int leftEdge() {
        return boxX;
    }

    /**
     * Shown while the box is empty, typing or not: a box focused as it opens would never show it otherwise. A hint
     * without words is none.
     */
    @Override
    public void setHint(Component hint) {
        this.hint = OptionalText.says(hint) ? hint.copy().withStyle(ChatFormatting.DARK_GRAY) : null;
    }

    private boolean overClear(double mouseX, double mouseY) {
        int cx = boxX + boxW - CLEAR_ROOM;
        int cy = boxY + (boxH - 8) / 2;
        return clearable && !getValue().isEmpty() && mouseX >= cx && mouseX < cx + 8 && mouseY >= cy
                && mouseY < cy + 8;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!isVisible()) {
            return;
        }
        RenderSystem.enableBlend();
        g.blitSprite(isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, boxX, boxY, boxW, boxH);
        RenderSystem.disableBlend();
        if (hint != null && getValue().isEmpty()) {
            g.drawString(font, hint, getX(), getY(), 0xFFFFFFFF, true);
        }
        super.renderWidget(g, mouseX, mouseY, partialTick);
        if (clearable && !getValue().isEmpty()) {
            PageDraw.cross(g, boxX + boxW - CLEAR_ROOM, boxY + (boxH - 8) / 2, overClear(mouseX, mouseY));
        }
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return clicked(mouseX, mouseY);
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return active && isVisible() && mouseX >= boxX && mouseX < boxX + boxW && mouseY >= boxY
                && mouseY < boxY + boxH;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (overClear(mouseX, mouseY)) {
            setValue("");
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1F, 0.35F));
            return;
        }
        super.onClick(mouseX, mouseY);
    }
}
