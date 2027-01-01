package rotp.core.api.control;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.JojoModLivingVariables;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;

/**
 * Owner-keyed {@link LiquidWalkingProvider}s: an add-on's beings are carried by the core's own liquid walking, the one of
 * Hamon. Hamon comes first: whoever knows its Liquid Walking and has the energy for it pays that and nothing else. Then
 * the first provider in the order of registration that carries the being is the one that is told of it. A provider that
 * throws a runtime exception carries nobody. To be registered on both sides, in the add-on's constructor.
 */
public final class LiquidWalkingProviders {
	private static final Map<ResourceLocation, LiquidWalkingProvider> PROVIDERS = new LinkedHashMap<>();
	private static volatile List<Registration> snapshot = List.of();

	private LiquidWalkingProviders() {}

	public static synchronized void register(ResourceLocation owner, LiquidWalkingProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, provider) != null) {
			throw new IllegalStateException("Duplicate liquid walking provider: " + owner);
		}
		List<Registration> registrations = new ArrayList<>(PROVIDERS.size());
		PROVIDERS.forEach((id, registered) -> registrations.add(new Registration(id, registered)));
		snapshot = List.copyOf(registrations);
	}

	/** Whether a provider's liquid carries this being. Nothing is changed. */
	@ApiStatus.Internal
	public static boolean carries(LivingEntity entity, FluidState fluid) {
		// the price may have taken the last of what the provider asks for: the step it was paid for still counts
		return !snapshot.isEmpty() && (carrierOf(entity, fluid) != null || wasCarriedIn(entity, entity.tickCount));
	}

	/** To be called when the liquid has carried a being for which {@link #carries} said yes. */
	@ApiStatus.Internal
	public static void onContact(LivingEntity entity, FluidState fluid) {
		if (wasCarriedIn(entity, entity.tickCount)) {
			return;
		}
		Registration carrier = carrierOf(entity, fluid);
		if (carrier == null) {
			return;
		}
		JojoModLivingVariables.get(entity).carriedOnLiquidTick = entity.tickCount;
		if (entity.level().isClientSide()) {
			return;
		}
		try {
			carrier.provider().onCarried(entity, fluid);
		}
		catch (RuntimeException failure) {
			logFailure(carrier, failure);
		}
	}

	/** Whether a provider's liquid carried the being in this tick of its own ({@code tickCount}). */
	@ApiStatus.Internal
	public static boolean wasCarriedIn(LivingEntity entity, int tickCount) {
		if (snapshot.isEmpty()) {
			return false;
		}
		JojoModLivingVariables variables = JojoModLivingVariables.getIfPresent(entity);
		return variables != null && variables.carriedOnLiquidTick == tickCount;
	}

	@Nullable
	private static Registration carrierOf(LivingEntity entity, FluidState fluid) {
		for (Registration registration : snapshot) {
			try {
				if (registration.provider().carries(entity, fluid)) {
					return registration;
				}
			}
			catch (RuntimeException failure) {
				logFailure(registration, failure);
			}
		}
		return null;
	}

	private static void logFailure(Registration registration, RuntimeException failure) {
		LogOnce.error(JojoMod.getLogger(), registration.owner(),
				"Liquid walking provider {} failed; this is logged once", registration.owner(), failure);
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(PROVIDERS.keySet());
	}

	static synchronized void resetForTests() {
		PROVIDERS.clear();
		snapshot = List.of();
	}

	private record Registration(ResourceLocation owner, LiquidWalkingProvider provider) {}
}
