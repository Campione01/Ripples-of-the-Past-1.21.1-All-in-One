package rotp.core.api.creature;

import java.util.Objects;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/**
 * A creature goes on as another one, with a body and an id of its own: a bitten villager as a zombie villager, a struck
 * pig as a zombified piglin. For whatever is kept by the id of a creature and is to go on with it. Posted on the server
 * game bus, once for a turn, for every {@link net.minecraft.world.entity.Mob#convertTo} whose new body was let into its
 * level, also of a mod that posts no {@link net.neoforged.neoforge.event.entity.living.LivingConversionEvent.Post}, and
 * for every other turn that event tells of. By then the Stand of the old body is the new one's, unless that one has one
 * of its own or may have none.
 *
 * <p>The old body leaves its level right after this, except where a mod tells of the turn late. It may be dead. The new
 * one may not be in its level yet.</p>
 */
public final class CreatureTurnedEvent extends Event {
	private final LivingEntity from;
	private final LivingEntity into;

	public CreatureTurnedEvent(LivingEntity from, LivingEntity into) {
		this.from = Objects.requireNonNull(from, "from");
		this.into = Objects.requireNonNull(into, "into");
	}

	/** The body it had. It is about to go, and has no Stand any more if the new one could take it. Never null. */
	public LivingEntity getFrom() {
		return from;
	}

	/** The body it has from now on. Never null. */
	public LivingEntity getInto() {
		return into;
	}
}
