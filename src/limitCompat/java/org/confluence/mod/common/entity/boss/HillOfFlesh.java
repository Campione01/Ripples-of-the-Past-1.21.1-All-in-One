package org.confluence.mod.common.entity.boss;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** HillOfFlesh owns the early check; its superclass owns the target policy. */
public final class HillOfFlesh extends BaseBoss {
	public DamageSource received;

	public HillOfFlesh(Level level) { super(level); }

	@Override public boolean hurt(DamageSource source, float amount) {
		received = source;
		if (source.getEntity() instanceof LivingEntity living && !canAttack(living)) return false;
		return super.hurt(source, amount * 0.5F);
	}
}
