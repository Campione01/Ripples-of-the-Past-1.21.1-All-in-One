package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.world.entity.EntityType;
import rotp.core.subsystems.creature.LifeClassification;

public final class LifeformKindRules {
	private static final Map<EntityType<?>, LifeformKindRule> RULES = new ConcurrentHashMap<>();

	private LifeformKindRules() {}

	/** Declares one of the registering mod's own entity types to be a creature kind. */
	public static void register(EntityType<?> type, LifeformKindRule rule) {
		RULES.put(Objects.requireNonNull(type), Objects.requireNonNull(rule));
		LifeClassification.invalidate();
	}

	@Nullable
	public static LifeformKindRule ruleFor(EntityType<?> type) {
		return RULES.get(type);
	}
}
