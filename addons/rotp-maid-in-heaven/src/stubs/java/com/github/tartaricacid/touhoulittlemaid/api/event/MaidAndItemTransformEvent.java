package com.github.tartaricacid.touhoulittlemaid.api.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class MaidAndItemTransformEvent extends Event {
    public MaidAndItemTransformEvent(EntityMaid maid, ItemStack item, CompoundTag data) {
        throw new UnsupportedOperationException();
    }

    public EntityMaid getMaid() {
        throw new UnsupportedOperationException();
    }

    public ItemStack getItem() {
        throw new UnsupportedOperationException();
    }

    public CompoundTag getData() {
        throw new UnsupportedOperationException();
    }

    public static class ToItem extends MaidAndItemTransformEvent {
        public ToItem(EntityMaid maid, ItemStack item, CompoundTag data) {
            super(maid, item, data);
        }
    }

    public static class ToMaid extends MaidAndItemTransformEvent {
        public ToMaid(EntityMaid maid, ItemStack item, CompoundTag data) {
            super(maid, item, data);
        }
    }
}
