package com.github.tartaricacid.touhoulittlemaid.api.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.Event;

/** Compile-only subset of the public TLM transformation event. */
public abstract class MaidAndItemTransformEvent extends Event {
    public EntityMaid getMaid() { throw new UnsupportedOperationException(); }
    public CompoundTag getData() { throw new UnsupportedOperationException(); }

    public static class ToItem extends MaidAndItemTransformEvent {}
}
