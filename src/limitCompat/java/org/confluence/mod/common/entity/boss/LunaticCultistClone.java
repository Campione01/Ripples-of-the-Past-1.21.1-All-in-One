package org.confluence.mod.common.entity.boss;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;

public final class LunaticCultistClone extends Cow {
	private final LunaticCultist master;

	public LunaticCultistClone(Level level, LunaticCultist master) {
		super(EntityType.COW, level);
		this.master = master;
	}

	@Override public boolean hurt(DamageSource source, float amount) {
		if (level().isClientSide()) return true;
		if (master != null && !master.isPerformingRitual() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		if (master != null && source.getEntity() instanceof LivingEntity attacker && master.canAttack(attacker)) {
			master.onEncounterHurt(source);
			master.onCloneHit(this);
		}
		discard();
		return true;
	}
}
