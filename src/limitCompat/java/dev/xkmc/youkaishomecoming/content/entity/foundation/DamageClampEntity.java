package dev.xkmc.youkaishomecoming.content.entity.foundation;

import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiFeatureSet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** Test-only call shapes used by the optional clamp and cooldown mixins. Strikes back, as every Youkai can. */
public class DamageClampEntity extends PathfinderMob {
	private final YoukaiFeatureSet features;
	private boolean dispatched;

	public DamageClampEntity(Level level, boolean cooldown) {
		super(EntityType.POLAR_BEAR, level);
		features = new YoukaiFeatureSet(cooldown);
	}

	public boolean shouldIgnore(LivingEntity attacker) { return false; }

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && features.damageFilter()) return false;
		if (source.getEntity() instanceof LivingEntity attacker && shouldIgnore(attacker)) return false;
		if (features.damageCoolDown()) return false;
		dispatched = true;
		try {
			return super.hurt(source, amount);
		}
		finally {
			dispatched = false;
		}
	}

	@Override
	protected void actuallyHurt(DamageSource source, float amount) {
		if (dispatched) hurtFinal(source, amount);
	}

	protected void hurtFinal(DamageSource source, float amount) {
		float applied = clampDamage(source, amount);
		damageContainers.peek().setNewDamage(applied);
		super.actuallyHurt(source, applied);
	}

	protected float clampDamage(DamageSource source, float amount) {
		return features.damageCoolDown() ? amount : Math.min(1, amount);
	}
}
