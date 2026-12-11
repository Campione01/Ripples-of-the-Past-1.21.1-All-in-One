package com.github.tartaricacid.touhoulittlemaid.api.task;

import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.datafixers.util.Pair;

import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.item.ItemStack;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public interface IMaidTask {
    ResourceLocation getUid();

    ItemStack getIcon();

    @Nullable
    SoundEvent getAmbientSound(EntityMaid maid);

    List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid);

    default boolean isEnable(EntityMaid maid) {
        throw new UnsupportedOperationException();
    }

    default boolean isHidden(EntityMaid maid) {
        throw new UnsupportedOperationException();
    }

    default List<Pair<String, Predicate<EntityMaid>>> getEnableConditionDesc(EntityMaid maid) {
        throw new UnsupportedOperationException();
    }

    default MutableComponent getName() {
        throw new UnsupportedOperationException();
    }

    default MenuProvider getTaskConfigGuiProvider(EntityMaid maid) {
        throw new UnsupportedOperationException();
    }
}
