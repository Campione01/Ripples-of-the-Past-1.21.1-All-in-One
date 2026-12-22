package server.ghostship;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Takes the blows of a boarded player only, and passes twice its loss on to the ship. */
public class AnchorEntity extends Cow implements Enemy {
	private final ShipEntity ship;

	public AnchorEntity(ShipEntity ship) {
		super(EntityType.COW, ship.level());
		this.ship = ship;
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
		setHealth(100);
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (!(source.getEntity() instanceof Player player) || !ship.boardingAccess.permits(ship, player)) return false;
		float before = getHealth();
		boolean accepted = super.hurt(source, amount);
		if (accepted) ship.hurtThroughAnchor(this, source, Math.max(0, before - getHealth()) * 2);
		return accepted;
	}
}
