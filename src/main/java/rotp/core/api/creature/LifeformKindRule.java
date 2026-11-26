package rotp.core.api.creature;

import net.minecraft.world.entity.Entity;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

/** A mod's rules for one of its own creature types. */
public interface LifeformKindRule {

	/** Whether this instance is a creature, including a creature transformed or housed by an ability. */
	default boolean isCreature(Entity entity) {
		return true;
	}

	default boolean recordable(Entity entity) {
		return isCreature(entity);
	}

	default boolean listable(EntitySubtype<?> kind) {
		return true;
	}
}
