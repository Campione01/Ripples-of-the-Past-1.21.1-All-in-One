package com.github.tartaricacid.touhoulittlemaid.entity.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public class EntityTombstone extends Entity {
    public EntityTombstone(EntityType<?> type, Level level) {
        super(type, level);
        throw new UnsupportedOperationException();
    }

    public void insertItem(ItemStack stack) {
        throw new UnsupportedOperationException();
    }

    public ItemStackHandler getItems() {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        throw new UnsupportedOperationException();
    }
}
