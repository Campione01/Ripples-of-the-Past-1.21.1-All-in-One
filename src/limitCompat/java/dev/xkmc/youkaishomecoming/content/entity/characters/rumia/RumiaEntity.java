package dev.xkmc.youkaishomecoming.content.entity.characters.rumia;

import dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import rotp.core.gametest.LimitBreakingGameTests;

/** Trades and is no Enemy. A blow worth her whole health brings out her EX form. */
public class RumiaEntity extends DamageClampEntity implements LimitBreakingGameTests.Shop {
	private boolean ex;

	public RumiaEntity(Level level) {
		super(level, false);
		grow(40);
	}

	public boolean isEx() { return ex; }

	private void grow(float health) {
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		setHealth(health);
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !isEx()) {
			if (amount >= getMaxHealth()) {
				grow(getMaxHealth() * 5);
				ex = true;
			}
			amount = Math.min(getMaxHealth() / 5, amount);
		}
		return super.hurt(source, amount);
	}

	@Override
	protected float clampDamage(DamageSource source, float amount) {
		return Math.min(getMaxHealth() / (isEx() ? 20 : 5), amount);
	}
}
