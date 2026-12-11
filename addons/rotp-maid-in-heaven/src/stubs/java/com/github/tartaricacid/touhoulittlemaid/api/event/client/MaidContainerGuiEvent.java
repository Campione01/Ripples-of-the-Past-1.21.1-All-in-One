package com.github.tartaricacid.touhoulittlemaid.api.event.client;

import java.util.Map;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;

import net.minecraft.client.gui.components.AbstractWidget;
import net.neoforged.bus.api.Event;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class MaidContainerGuiEvent extends Event {
    public MaidContainerGuiEvent(AbstractMaidContainerGui<?> gui, int leftPos, int topPos,
            Map<String, AbstractWidget> buttons) {
        throw new UnsupportedOperationException();
    }

    public AbstractMaidContainerGui<?> getGui() {
        throw new UnsupportedOperationException();
    }

    public int getLeftPos() {
        throw new UnsupportedOperationException();
    }

    public int getTopPos() {
        throw new UnsupportedOperationException();
    }

    public static class Init extends MaidContainerGuiEvent {
        public Init(AbstractMaidContainerGui<?> gui, int leftPos, int topPos, Map<String, AbstractWidget> buttons) {
            super(gui, leftPos, topPos, buttons);
        }

        public void addButton(String key, AbstractWidget widget) {
            throw new UnsupportedOperationException();
        }
    }
}
