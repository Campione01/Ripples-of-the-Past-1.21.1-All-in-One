package server.ghostship;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Below half health this boss takes a fifth of a hit, cut in its mod's damage handler. */
public class ShipEntity extends Cow implements Enemy {
	public final BoardingAccess boardingAccess = new BoardingAccess();
	private int transfers;

	public ShipEntity(Level level) {
		super(EntityType.COW, level);
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(600);
		setHealth(600);
	}

	public boolean enraged() { return getHealth() <= getMaxHealth() / 2; }
	public boolean receivingAnchorDamage() { return transfers > 0; }

	/** Asks for the boarded player a second time, after the anchor did. */
	public boolean hurtThroughAnchor(AnchorEntity anchor, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof Player player) || !boardingAccess.permits(this, player)) return false;
		transfers++;
		invulnerableTime = 0;
		try {
			return super.hurt(source, amount);
		}
		finally {
			transfers--;
		}
	}
}
