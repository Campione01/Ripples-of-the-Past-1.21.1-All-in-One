package rotp.core.api.fate;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/**
 * What brought a node's result about, kept so that it comes again with the result: the hurt and the death message of
 * its damage type, the credit to its attacker if he is there, the picture an add-on registered for it.
 *
 * @param damageType   the damage type's id, if damage did it
 * @param attacker     who is to blame (the shooter of an arrow), with his entity type and his name as it was shown
 * @param direct       what touched the subject (the arrow)
 * @param ability      the Stand or ability that dealt it, when its code said so
 * @param visual       the cause visual to show, if not the one registered for the ability or the damage type
 */
public record FateCause(
		@Nullable ResourceLocation damageType,
		@Nullable UUID attacker,
		@Nullable ResourceLocation attackerType,
		String attackerName,
		@Nullable UUID direct,
		@Nullable ResourceLocation directType,
		@Nullable ResourceLocation ability,
		@Nullable ResourceLocation visual) {

	public static final FateCause NONE = new FateCause(null, null, null, "", null, null, null, null);

	public FateCause {
		attackerName = attackerName != null ? attackerName : "";
	}

	/** The cause a damage source names. */
	public static FateCause of(DamageSource source, @Nullable ResourceLocation ability) {
		Entity attacker = source.getEntity();
		Entity direct = source.getDirectEntity();
		ResourceLocation type = source.typeHolder().unwrapKey().map(key -> key.location()).orElse(null);
		return new FateCause(type,
				attacker != null ? attacker.getUUID() : null,
				attacker != null ? BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()) : null,
				attacker != null ? attacker.getDisplayName().getString() : "",
				direct != null && direct != attacker ? direct.getUUID() : null,
				direct != null && direct != attacker ? BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType()) : null,
				ability, null);
	}

	/** A cause that is an ability or a state of an add-on, with no damage source. */
	public static FateCause ofAbility(ResourceLocation ability) {
		return new FateCause(null, null, null, "", null, null, ability, null);
	}

	/** A cause of a given damage type with nobody to blame: a blast that was settled and never dealt. */
	public static FateCause ofDamageType(ResourceLocation damageType, @Nullable ResourceLocation ability) {
		return new FateCause(damageType, null, null, "", null, null, ability, null);
	}

	public FateCause withAttacker(Entity attacker) {
		return new FateCause(damageType, attacker.getUUID(), BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()),
				attacker.getDisplayName().getString(), direct, directType, ability, visual);
	}

	public FateCause withVisual(ResourceLocation shown) {
		return new FateCause(damageType, attacker, attackerType, attackerName, direct, directType, ability, shown);
	}

	/** The registry key a cause visual is looked up by: the named one, else the ability, else the damage type. */
	@Nullable
	public ResourceLocation visualKey() {
		return visual != null ? visual : ability != null ? ability : damageType;
	}
}
