package com.github.tartaricacid.touhoulittlemaid.api.event;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityTombstone;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public class MaidTombstoneEvent extends Event implements ICancellableEvent {
    public MaidTombstoneEvent(EntityMaid maid, EntityTombstone tombstone) {
        throw new UnsupportedOperationException();
    }

    public EntityMaid getMaid() {
        throw new UnsupportedOperationException();
    }

    public EntityTombstone getTombstone() {
        throw new UnsupportedOperationException();
    }
}
