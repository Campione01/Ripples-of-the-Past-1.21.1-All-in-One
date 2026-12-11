package com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.AbstractMaidContainer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class AbstractMaidContainerGui<T extends AbstractMaidContainer> extends AbstractContainerScreen<T> {
    protected final EntityMaid maid;

    public AbstractMaidContainerGui(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        throw new UnsupportedOperationException();
    }

    protected void initAdditionWidgets() {
        throw new UnsupportedOperationException();
    }

    protected void renderAddition(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void containerTick() {
        throw new UnsupportedOperationException();
    }

    public EntityMaid getMaid() {
        throw new UnsupportedOperationException();
    }
}
