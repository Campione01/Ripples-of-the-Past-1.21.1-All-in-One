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
	private static final Map<ResourceLocation, Predicate<Entity>> RULES = new LinkedHashMap<>();
	private static volatile List<Map.Entry<ResourceLocation, Predicate<Entity>>> rules = List.of();

	private WorldStateExemptions() {}

	public static synchronized void register(ResourceLocation owner, Predicate<Entity> rule) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(rule, "rule");
		if (RULES.putIfAbsent(owner, rule) != null) {
			throw new IllegalStateException("Duplicate world-state exemption: " + owner);
		}
		rules = List.copyOf(RULES.entrySet());
	}

	public static boolean isExempt(Entity entity) {
		for (var entry : rules) {
			try {
				if (entry.getValue().test(entity)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("World-state exemption {} failed.", entry.getKey(), error);
			}
		}
		return false;
	}
}
