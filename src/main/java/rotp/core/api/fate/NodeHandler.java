package rotp.core.api.fate;

import net.minecraft.world.entity.LivingEntity;

/**
 * Brings a node of an add-on's kind about: the state it recorded, with no conditions (no cost, no cooldown, no
 * requirement). Called on the server thread when the node comes due and its subject is there.
 */
@FunctionalInterface
public interface NodeHandler {
	void apply(LivingEntity subject, FateNode node);
}
