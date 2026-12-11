package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public class ItemFilm extends AbstractStoreMaidItem {
    public ItemFilm() {
        super(null);
    }

    public static ItemStack maidToFilm(EntityMaid maid) {
        throw new UnsupportedOperationException();
    }

    public static void filmToMaid(ItemStack film, Level level, BlockPos pos, Player player) {
        throw new UnsupportedOperationException();
    }
}
