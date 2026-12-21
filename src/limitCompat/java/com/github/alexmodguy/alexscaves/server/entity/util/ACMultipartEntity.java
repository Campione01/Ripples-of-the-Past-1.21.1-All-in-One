package com.github.alexmodguy.alexscaves.server.entity.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.PartEntity;

/** Server-side shape only. Vanilla melee is relayed separately by the client. */
public class ACMultipartEntity<T extends Entity> extends PartEntity<T> {
	public ACMultipartEntity(T parent) { super(parent); }

	@Override public boolean hurt(DamageSource source, float amount) { return false; }
	@Override public boolean fireImmune() { return true; }
	@Override public boolean isPickable() { return true; }
	@Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
	@Override protected void readAdditionalSaveData(CompoundTag tag) {}
	@Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
