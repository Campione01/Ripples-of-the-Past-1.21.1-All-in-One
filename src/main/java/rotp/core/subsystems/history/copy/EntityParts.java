package rotp.core.subsystems.history.copy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/**
 * What every creature has beside what it holds: health, effects and attributes. A copy keeps them on their own where the
 * type's saved data is not enough, and they are made equal, never added.
 */
final class EntityParts {
	static final String HEALTH = "health";
	/** The effects in what the game saves of a creature. */
	static final String OWN_EFFECTS = "active_effects";
	private static final String ABSORPTION = "absorption";
	private static final String EFFECTS = "effects";
	/** The attributes in the parts, and in what the game saves of a creature. */
	static final String ATTRIBUTES = "attributes";
	// as the game names them in an attribute's saved data
	private static final String ATTRIBUTE_ID = "id";
	private static final String MODIFIERS = "modifiers";
	private static final String MODIFIER_ID = "id";

	private EntityParts() {}

	static void read(LivingEntity creature, CompoundTag parts) {
		parts.putFloat(HEALTH, creature.getHealth());
		parts.putFloat(ABSORPTION, creature.getAbsorptionAmount());
		parts.put(ATTRIBUTES, creature.getAttributes().save());
		ListTag effects = new ListTag();
		for (MobEffectInstance effect : creature.getActiveEffects()) {
			effects.add(effect.save());
		}
		parts.put(EFFECTS, effects);
	}

	/** The same out of what the game saves of a creature; empty if its type does not save that. */
	static CompoundTag ofWhole(CompoundTag copy) {
		CompoundTag parts = new CompoundTag();
		if (copy.contains("Health", Tag.TAG_ANY_NUMERIC)) {
			parts.putFloat(HEALTH, copy.getFloat("Health"));
			parts.putFloat(ABSORPTION, copy.getFloat("AbsorptionAmount"));
			parts.put(ATTRIBUTES, copy.getList(ATTRIBUTES, Tag.TAG_COMPOUND));
			parts.put(EFFECTS, copy.getList(OWN_EFFECTS, Tag.TAG_COMPOUND));
		}
		return parts;
	}

	static void make(LivingEntity creature, CompoundTag parts) {
		if (!parts.contains(HEALTH)) {
			return;
		}
		Map<Holder<MobEffect>, MobEffectInstance> effects = new HashMap<>();
		for (Tag saved : parts.getList(EFFECTS, Tag.TAG_COMPOUND)) {
			MobEffectInstance effect = MobEffectInstance.load((CompoundTag) saved);
			if (effect != null) {
				effects.put(effect.getEffect(), effect);
			}
		}
		for (MobEffectInstance effect : List.copyOf(creature.getActiveEffects())) {
			if (!effect.equals(effects.get(effect.getEffect()))) {
				creature.removeEffect(effect.getEffect());
				if (creature.removeEffectNoUpdate(effect.getEffect()) != null) {
					// another mod forbade the removal: at the mark the effect was not there or was another
					effect.getEffect().value().removeAttributeModifiers(creature.getAttributes());
				}
			}
		}
		makeAttributes(creature, parts.getList(ATTRIBUTES, Tag.TAG_COMPOUND));
		for (MobEffectInstance effect : effects.values()) {
			if (!creature.hasEffect(effect.getEffect())) {
				creature.forceAddEffect(effect, null);
				// another mod forbids it now: at the mark it was there, and a load would not ask either
				creature.getActiveEffectsMap().putIfAbsent(effect.getEffect(), effect);
			}
		}
		// what the attributes and effects allow is known only now
		if (creature.getHealth() != parts.getFloat(HEALTH)) {
			creature.setHealth(parts.getFloat(HEALTH));
		}
		if (creature.getAbsorptionAmount() != parts.getFloat(ABSORPTION)) {
			creature.setAbsorptionAmount(parts.getFloat(ABSORPTION));
		}
	}

	static void makeAttributes(LivingEntity creature, ListTag marked) {
		Map<Holder<Attribute>, Set<ResourceLocation>> ofEffects = new HashMap<>();
		for (MobEffectInstance effect : creature.getActiveEffects()) {
			effect.getEffect().value().createModifiers(effect.getAmplifier(), (attribute, modifier) ->
					ofEffects.computeIfAbsent(attribute, any -> new HashSet<>()).add(modifier.id()));
		}
		Map<String, CompoundTag> then = byId(marked);
		Map<String, CompoundTag> now = byId(creature.getAttributes().save());
		Set<String> ids = new HashSet<>(then.keySet());
		ids.addAll(now.keySet());
		for (String id : ids) {
			CompoundTag target = then.get(id);
			CompoundTag present = now.get(id);
			ResourceLocation key = ResourceLocation.tryParse(id);
			Holder<Attribute> attribute = key != null ? BuiltInRegistries.ATTRIBUTE.getHolder(key).orElse(null) : null;
			if (attribute == null || Objects.equals(target, present)) {
				continue;
			}
			AttributeInstance instance = creature.getAttributes().getInstance(attribute);
			if (instance == null) {
				continue;
			}
			// only these are saved; what worn armour adds stays with the armour, and what an effect adds with the effect
			for (Tag modifier : present != null ? present.getList(MODIFIERS, Tag.TAG_COMPOUND) : new ListTag()) {
				ResourceLocation modifierId = ResourceLocation.tryParse(((CompoundTag) modifier).getString(MODIFIER_ID));
				if (modifierId != null && !ofEffects.getOrDefault(attribute, Set.of()).contains(modifierId)) {
					instance.removeModifier(modifierId);
				}
			}
			if (target != null) {
				instance.load(target);
			}
			else {
				instance.setBaseValue(defaultBase(creature, attribute, instance.getBaseValue()));
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static double defaultBase(LivingEntity creature, Holder<Attribute> attribute, double otherwise) {
		EntityType<? extends LivingEntity> type = (EntityType<? extends LivingEntity>) creature.getType();
		return DefaultAttributes.hasSupplier(type) && DefaultAttributes.getSupplier(type).hasAttribute(attribute)
				? DefaultAttributes.getSupplier(type).getBaseValue(attribute) : otherwise;
	}

	private static Map<String, CompoundTag> byId(ListTag attributes) {
		Map<String, CompoundTag> byId = new HashMap<>();
		for (Tag saved : attributes) {
			byId.put(((CompoundTag) saved).getString(ATTRIBUTE_ID), (CompoundTag) saved);
		}
		return byId;
	}
}
