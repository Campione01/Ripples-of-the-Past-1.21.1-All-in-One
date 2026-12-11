package com.github.tartaricacid.touhoulittlemaid.inventory.container;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class AbstractMaidContainer extends AbstractContainerMenu {
    protected final EntityMaid maid;

    public AbstractMaidContainer(MenuType<?> type, int id, Inventory inventory, int entityId) {
        super(type, id);
        throw new UnsupportedOperationException();
    }

    protected void addPlayerInv(Inventory inventory) {
        throw new UnsupportedOperationException();
    }

    public EntityMaid getMaid() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void removed(Player player) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean stillValid(Player player) {
        throw new UnsupportedOperationException();
    }
}
