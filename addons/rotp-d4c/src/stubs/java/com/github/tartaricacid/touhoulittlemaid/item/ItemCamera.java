package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Compile-only entry used by the backup command in TLM 1.5.3. */
public final class ItemCamera {
    private ItemCamera() {}

    public static void spawnMaidPhoto(Level level, CompoundTag data, Player player) {
        throw new UnsupportedOperationException();
    }
}
