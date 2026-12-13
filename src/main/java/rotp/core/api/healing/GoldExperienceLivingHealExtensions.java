package rotp.core.api.healing;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.mechanics.JojoDefinitions;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Each query or notification sees providers in registration order, without locking during callbacks. */
public final class GoldExperienceLivingHealExtensions {
	private static volatile Map<ResourceLocation, GoldExperienceLivingHealExtension> extensions = Map.of();

	private GoldExperienceLivingHealExtensions() {}

	public static synchronized void register(ResourceLocation owner, GoldExperienceLivingHealExtension extension) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(extension, "extension");
		var updated = new LinkedHashMap<>(extensions);
		if (updated.putIfAbsent(owner, extension) != null) {
			throw new IllegalStateException("Duplicate Gold Experience living heal extension: " + owner);
		}
		extensions = Collections.unmodifiableMap(updated);
	}

	@ApiStatus.Internal
	public static boolean hasHealableCondition(LivingEntity target, LivingEntity healer) {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(healer, "healer");
		for (var entry : extensions.entrySet()) {
			try {
				if (entry.getValue().hasHealableCondition(target, healer)) {
					return true;
				}
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Gold Experience living heal extension {} failed during target check.",
						entry.getKey(), error);
			}
		}
		return false;
	}

	@ApiStatus.Internal
	public static void afterLivingHeal(GoldExperienceLivingHealContext context) {
		Objects.requireNonNull(context, "context");
		if (context.target().level().isClientSide() || !context.target().isAlive()
				|| JojoDefinitions.isDyingBody(context.target())) {
			return;
		}
		for (var entry : extensions.entrySet()) {
			try {
				entry.getValue().afterLivingHeal(context);
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error("Gold Experience living heal extension {} failed after healing.",
						entry.getKey(), error);
			}
		}
	}
}
