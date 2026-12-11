package com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.task;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.task.TaskConfigContainer;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class MaidTaskConfigGui<T extends TaskConfigContainer> extends AbstractMaidContainerGui<T> {
    public MaidTaskConfigGui(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public void onClose() {
        throw new UnsupportedOperationException();
    }
}
