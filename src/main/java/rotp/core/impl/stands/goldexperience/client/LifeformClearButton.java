package rotp.core.impl.stands.goldexperience.client;

import rotp.core.config.client.screen.PaperKit;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Clears a search field: 1.16's red cross on a paper button; with nothing to clear only the outline and a faint cross. */
public final class LifeformClearButton extends PaperKit.Action {
    private static final float FAINT = 0.35F;
    private final Component name;

    public LifeformClearButton(int x, int y, Component name, Runnable press) {
        super(x, y, PaperKit.CONTROL_HEIGHT, PaperKit.CONTROL_HEIGHT, Component.empty(), press);
        this.name = name;
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        RenderSystem.enableBlend();
        graphics.setColor(1F, 1F, 1F, active ? 1F : FAINT);
        graphics.blitSprite(active && isHovered() ? LifeformFrame.CLEAR_HIGHLIGHTED : LifeformFrame.CLEAR,
                getX() + (width - 8) / 2, getY() + (height - 7) / 2, 8, 7);
        graphics.setColor(1F, 1F, 1F, 1F);
    }

    @Override
    protected MutableComponent createNarrationMessage() {
        return wrapDefaultNarrationMessage(name);
    }
}
