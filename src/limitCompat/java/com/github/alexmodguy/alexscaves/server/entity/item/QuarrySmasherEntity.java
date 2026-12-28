package com.github.alexmodguy.alexscaves.server.entity.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** A machine has a damage counter but no living hurt cooldown. */
public final class QuarrySmasherEntity extends Entity {
	public final QuarrySmasherHeadEntity head = new QuarrySmasherHeadEntity(this);
	public int damageSustained;

	public QuarrySmasherEntity(Level level) { super(EntityType.BOAT, level); }

	@Override public boolean hurt(DamageSource source, float amount) {
		if (isInvulnerableTo(source)) return false;
		damageSustained += (int) amount;
		return true;
	}
	@Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
	@Override protected void readAdditionalSaveData(CompoundTag tag) {}
	@Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
