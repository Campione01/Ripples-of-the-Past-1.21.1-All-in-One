package dev.xkmc.youkaishomecoming.content.entity.youkai;

import dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** The inherited hurt method dispatches this check before the cooldown and the base hurt. */
public final class YoukaiEntity extends DamageClampEntity {
	public LivingEntity checked;

	public YoukaiEntity(Level level) { super(level, false); }

	@Override public boolean shouldIgnore(LivingEntity attacker) {
		checked = attacker;
		return !attacker.canBeSeenAsEnemy();
	}
}
