package org.confluence.mod.common.entity.boss;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Isolated shape of BaseBoss.canAttack. */
public class BaseBoss extends Cow {
	public LivingEntity checked;
	public LivingEntity retaliationTarget;
	public BaseBoss retaliationOwner;

	public BaseBoss(Level level) { super(EntityType.COW, level); }

	@Override public boolean canAttack(LivingEntity candidate) {
		checked = candidate;
		return (candidate instanceof Player || candidate == retaliationTarget || candidate == retaliationOwner
				|| candidate == getTarget() || candidate == getLastHurtByMob()) && super.canAttack(candidate);
	}
}
