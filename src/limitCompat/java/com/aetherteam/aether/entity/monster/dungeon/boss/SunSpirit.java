package com.aetherteam.aether.entity.monster.dungeon.boss;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.level.Level;

/** Test-only shape of the boss: it never takes a target, and refuses the same blows in its fight as before it. */
public class SunSpirit extends Stray {
	private boolean bossFight;

	public SunSpirit(Level level) { super(EntityType.STRAY, level); }

	public boolean isBossFight() { return bossFight; }
	public void setBossFight(boolean isFighting) { bossFight = isFighting; }

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return isRemoved() || !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}
}
