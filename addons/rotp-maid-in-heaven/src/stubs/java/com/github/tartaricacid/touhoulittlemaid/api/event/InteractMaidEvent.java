package com.github.tartaricacid.touhoulittlemaid.api.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public class InteractMaidEvent extends Event implements ICancellableEvent {
    public InteractMaidEvent(Player player, EntityMaid maid, ItemStack stack) {
        throw new UnsupportedOperationException();
    }

    public Player getPlayer() {
        throw new UnsupportedOperationException();
    }

    public EntityMaid getMaid() {
        throw new UnsupportedOperationException();
    }

    public ItemStack getStack() {
        throw new UnsupportedOperationException();
    }

    public Level getWorld() {
        throw new UnsupportedOperationException();
    }
}
