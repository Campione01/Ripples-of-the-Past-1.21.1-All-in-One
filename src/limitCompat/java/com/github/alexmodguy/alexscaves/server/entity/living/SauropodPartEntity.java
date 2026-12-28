package com.github.alexmodguy.alexscaves.server.entity.living;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.entity.PartEntity;

/** Independent server relay target in Alex's Caves 2.0.10. */
public final class SauropodPartEntity extends PartEntity<LivingEntity> {
	public SauropodPartEntity(LivingEntity parent) { super(parent); }

	@Override public boolean isInvulnerableTo(DamageSource source) {
		return super.isInvulnerableTo(source) || getParent().isInvulnerableTo(source)
				|| source.getEntity() != null && getParent().isPassengerOfSameVehicle(source.getEntity());
	}

	@Override public boolean hurt(DamageSource source, float amount) { return false; }
	@Override public boolean fireImmune() { return true; }
	@Override public boolean isPickable() { return true; }
	@Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
	@Override protected void readAdditionalSaveData(CompoundTag tag) {}
	@Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
