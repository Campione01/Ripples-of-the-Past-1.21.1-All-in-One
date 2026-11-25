package rotp.core.api.creature;

import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.Event;

/** Posted on the NeoForge bus, on the server, when a creature's order begins or ends. Not cancellable. */
public abstract class CreatureOrderEvent extends Event {
	private final Mob creature;
	private final OrderView order;

	protected CreatureOrderEvent(Mob creature, OrderView order) {
		this.creature = creature;
		this.order = order;
	}

	public Mob getCreature() {
		return creature;
	}

	public OrderView getOrder() {
		return order;
	}

	/** An order began (not when one is given back after a reload or a Go to). */
	public static final class Started extends CreatureOrderEvent {
		public Started(Mob creature, OrderView order) {
			super(creature, order);
		}
	}

	public static final class Stopped extends CreatureOrderEvent {
		private final OrderEndReason reason;

		public Stopped(Mob creature, OrderView order, OrderEndReason reason) {
			super(creature, order);
			this.reason = reason;
		}

		public OrderEndReason getReason() {
			return reason;
		}
	}
}
