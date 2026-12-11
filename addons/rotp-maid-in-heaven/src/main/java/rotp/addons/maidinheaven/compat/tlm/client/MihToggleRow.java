package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.function.BooleanSupplier;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * A switch as one of TLM's setting rows (its maid config page): a khaki row with the setting's name and a value cell
 * at the right end, which turns teal with its two arrows while the mouse is on the row. As in TLM's MaidConfigButton,
 * only the two arrows take a click (10 px each at the same places of its 164 px row); the label is text.
 */
public final class MihToggleRow extends AbstractButton {
    public static final int HEIGHT = 13;
    public static final int VALUE_WIDTH = 45;
    // TLM's hit areas, from the row's right end: the left arrow 44..34 px in, the right arrow the last 10 px
    private static final int ARROW_ZONE = 10;
    private static final int ARROW_ZONE_LEFT = 44;
    private static final String VALUE = MaidInHeavenAddon.MOD_ID + ".panel.value.";

    private final BooleanSupplier state;
    private final Runnable onToggle;

    public MihToggleRow(int x, int y, int width, Component label, BooleanSupplier state, Runnable onToggle) {
        super(x, y, width, HEIGHT, label);
        this.state = state;
        this.onToggle = onToggle;
    }

    @Override
    public void onPress() {
        onToggle.run();
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        if (!active || !visible || mouseY < getY() || mouseY > getY() + getHeight()) {
            return false;
        }
        int right = getX() + getWidth();
        return mouseX >= right - ARROW_ZONE_LEFT && mouseX <= right - ARROW_ZONE_LEFT + ARROW_ZONE
                || mouseX >= right - ARROW_ZONE && mouseX <= right;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        int valueX = x + getWidth() - VALUE_WIDTH;
        // TLM lights a row only under the mouse; keyboard focus lights it too, but a click's focus does not linger
        boolean hovered = active
                && (isHovered() || isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard());
        MihUi.sprite(graphics, MihUi.ROW, x, y, getWidth() - VALUE_WIDTH, HEIGHT);
        MihUi.sprite(graphics, hovered ? MihUi.VALUE_HOVER : MihUi.ROW, valueX, y, VALUE_WIDTH, HEIGHT);
        MihUi.line(graphics, font, getMessage(), x + 5, y, valueX - 3, y + HEIGHT,
                active ? MihUi.TEXT_ROW : MihUi.TEXT_DISABLED, false, false);
        int arrowY = y + (HEIGHT - MihUi.ARROW_HEIGHT) / 2;
        if (hovered) {
            MihUi.sprite(graphics, MihUi.ARROW_LEFT, valueX + 3, arrowY, MihUi.ARROW_WIDTH, MihUi.ARROW_HEIGHT);
            MihUi.sprite(graphics, MihUi.ARROW_RIGHT, valueX + VALUE_WIDTH - 3 - MihUi.ARROW_WIDTH, arrowY,
                    MihUi.ARROW_WIDTH, MihUi.ARROW_HEIGHT);
        }
        MihUi.line(graphics, font, value(), valueX + 9, y, valueX + VALUE_WIDTH - 9, y + HEIGHT,
                active ? MihUi.TEXT_VALUE : MihUi.TEXT_DISABLED, false, true);
    }

    private Component value() {
        return Component.translatable(VALUE + (state.getAsBoolean() ? "on" : "off"));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE,
                CommonComponents.optionNameValue(getMessage(), value()));
    }
}
