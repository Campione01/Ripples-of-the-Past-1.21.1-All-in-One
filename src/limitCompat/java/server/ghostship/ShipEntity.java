package server.ghostship;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/** Below half health this boss takes a fifth of a hit, cut in its mod's damage handler. */
public class ShipEntity extends Cow implements Enemy {
	public ShipEntity(Level level) {
		super(EntityType.COW, level);
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(600);
		setHealth(600);
	}

	public boolean enraged() { return getHealth() <= getMaxHealth() / 2; }
	public boolean receivingAnchorDamage() { return false; }
}
