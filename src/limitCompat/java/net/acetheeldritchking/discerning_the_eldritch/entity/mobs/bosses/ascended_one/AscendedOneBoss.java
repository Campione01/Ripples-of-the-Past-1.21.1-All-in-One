package net.acetheeldritchking.discerning_the_eldritch.entity.mobs.bosses.ascended_one;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/** The cap of this boss lies in its mod's damage handler. */
public class AscendedOneBoss extends Cow implements Enemy {
	public AscendedOneBoss(Level level) {
		super(EntityType.COW, level);
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(600);
		setHealth(600);
	}
}
