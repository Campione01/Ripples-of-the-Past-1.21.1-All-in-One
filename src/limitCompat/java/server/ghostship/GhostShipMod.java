package server.ghostship;

import java.util.function.Consumer;

import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** The handler is a lambda of the constructor, as in the mod. A test registers it. */
public class GhostShipMod {
	public GhostShipMod(Consumer<Consumer<LivingDamageEvent.Pre>> bus) {
		bus.accept(event -> {
			if (event.getEntity() instanceof ShipEntity ship && ship.enraged() && !ship.receivingAnchorDamage()
					&& !event.getSource().is(DamageTypes.GENERIC_KILL)) {
				event.setNewDamage(event.getNewDamage() * 0.2F);
			}
		});
	}
}
