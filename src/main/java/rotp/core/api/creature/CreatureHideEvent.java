package rotp.core.api.creature;

import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.Event;

/** A creature held hidden (CreatureDisguise.hold) came out (NeoForge bus, server). */
public abstract class CreatureHideEvent extends Event {
	/** Why it came out. */
	public enum Reason {
		/** {@link CreatureDisguise#release}: its order ended, its owner revealed it, an add-on let it out. */
		RELEASED,
		/** Its block was broken or replaced, or the entity it was in is gone. */
		PLACE_LOST
	}

	private final Mob creature;

	protected CreatureHideEvent(Mob creature) {
		this.creature = creature;
	}

	public Mob getCreature() {
		return creature;
	}

	public static final class Released extends CreatureHideEvent {
		private final Reason reason;

		public Released(Mob creature, Reason reason) {
			super(creature);
			this.reason = reason;
		}

		public Reason getReason() {
			return reason;
		}
	}
}
