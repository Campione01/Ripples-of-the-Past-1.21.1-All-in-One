package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public abstract class AbstractStoreMaidItem extends Item {
    public AbstractStoreMaidItem(Item.Properties properties) {
        super(properties);
    }

    public static void storeMaidData(ItemStack stack, EntityMaid maid) {
        throw new UnsupportedOperationException();
    }

    public InteractionResult spawnFromStore(UseOnContext context, Player player, Level level, EntityMaid maid,
            Runnable onSpawned) {
        throw new UnsupportedOperationException();
    }
}
