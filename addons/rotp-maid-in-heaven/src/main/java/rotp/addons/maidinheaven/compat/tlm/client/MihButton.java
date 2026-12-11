package rotp.addons.maidinheaven.compat.tlm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A vanilla button drawn as TLM's: grey with cut corners, lavender under the mouse, red while it asks to confirm. */
public class MihButton extends Button {
    private boolean confirm;

    public MihButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    public void setConfirm(boolean confirm) {
        this.confirm = confirm;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean hovered = isHoveredOrFocused();
        MihUi.sprite(graphics, MihUi.buttonSprite(active, hovered, confirm), getX(), getY(), getWidth(), getHeight());
        MihUi.line(graphics, Minecraft.getInstance().font, getMessage(), getX() + 3, getY(), getX() + getWidth() - 3,
                getY() + getHeight(), MihUi.buttonText(active, hovered, confirm),
                MihUi.buttonShadow(active, hovered, confirm), true);
    }
}
