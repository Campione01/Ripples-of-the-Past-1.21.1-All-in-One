package rotp.core.api.creature;

import net.minecraft.world.entity.Entity;
import net.minecraft.nbt.CompoundTag;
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

	default boolean bornWithAbility() {
		return false;
	}

	/** Appearance data owned by this kind's mod. The gene library bounds the encoded size. */
	default CompoundTag copyData(Entity entity) {
		return new CompoundTag();
	}

	default void applyCopyData(Entity entity, CompoundTag data) {}
}
