package rotp.core.api.stand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import rotp.core.core.JojoMod;

/** Rules for entities that world states do not hold. Register paired client/server rules for client-side queries. */
public final class WorldStateExemptions {
	private static final Map<ResourceLocation, Rule> RULES = new LinkedHashMap<>();
	private static volatile List<Map.Entry<ResourceLocation, Rule>> rules = List.of();

	private WorldStateExemptions() {}

	/** An exemption from every world state, the absolute time stop included. */
	public static synchronized void register(ResourceLocation owner, Predicate<Entity> rule) {
		register(owner, rule, rule);
	}

	/**
	 * An exemption that frees the entities of {@code rule} from the world states, and only those of
	 * {@code absoluteStopRule} from the absolute time stop (Over Heaven's): an entity can be exempt from the world
	 * states and still be held by that stop.
	 */
	public static synchronized void register(ResourceLocation owner, Predicate<Entity> rule,
			Predicate<Entity> absoluteStopRule) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(rule, "rule");
		Objects.requireNonNull(absoluteStopRule, "absoluteStopRule");
		if (RULES.putIfAbsent(owner, new Rule(rule, absoluteStopRule)) != null) {
			throw new IllegalStateException("Duplicate world-state exemption: " + owner);
		}
		rules = List.copyOf(RULES.entrySet());
	}

	public static boolean isExempt(Entity entity) {
		return anyRule(entity, false);
	}

	/** Whether the absolute time stop leaves the entity free. */
	public static boolean isExemptFromAbsoluteStop(Entity entity) {
		return anyRule(entity, true);
	}

	private static boolean anyRule(Entity entity, boolean absoluteStop) {
		for (var entry : rules) {
			try {
				Rule rule = entry.getValue();
				if ((absoluteStop ? rule.absoluteStop() : rule.general()).test(entity)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("World-state exemption {} failed.", entry.getKey(), error);
			}
		}
		return false;
	}

	private record Rule(Predicate<Entity> general, Predicate<Entity> absoluteStop) {}
}
