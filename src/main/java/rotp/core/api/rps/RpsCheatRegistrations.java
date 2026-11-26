package rotp.core.api.rps;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;

/**
 * Declarative registrations for core-owned RPS cheat behavior.
 *
 * <p>This API intentionally exposes no executor callback and no game state.
 * The server re-resolves the player's power before executing a closed
 * cheat kind.</p>
 */
public final class RpsCheatRegistrations {
	private static final Map<ResourceLocation, Registration> REGISTRATIONS =
			new LinkedHashMap<>();
	private static volatile List<Registration> snapshot = List.of();

	private RpsCheatRegistrations() {}

	public static void registerStand(ResourceLocation owner, Supplier<? extends StandType> standType, RpsCheatSpec spec) {
		register(owner, PowerKind.STAND, standType, spec);
	}

	public static void registerPlayerPower(ResourceLocation owner, Supplier<? extends PlayerPowerType<?>> powerType, RpsCheatSpec spec) {
		register(owner, PowerKind.PLAYER_POWER, powerType, spec);
	}

	private static synchronized void register(ResourceLocation owner, PowerKind powerKind,
			Supplier<? extends PowerType> powerType, RpsCheatSpec spec) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(powerType, "powerType");
		Objects.requireNonNull(spec, "spec");
		Registration registration = new Registration(owner, powerKind, powerType, spec);
		if (REGISTRATIONS.putIfAbsent(owner, registration) != null) {
			throw new IllegalStateException(
					"Duplicate RPS cheat registration owner: " + owner);
		}
		snapshot = List.copyOf(
				new ArrayList<>(REGISTRATIONS.values()));
	}

	public static Optional<RpsCheatRegistration> find(StandPower power) {
		return findPower(power, PowerKind.STAND);
	}

	public static Optional<RpsCheatRegistration> findPlayerPower(PlayerPower power) {
		return findPower(power, PowerKind.PLAYER_POWER);
	}

	private static Optional<RpsCheatRegistration> findPower(Power<?> power, PowerKind powerKind) {
		if (power == null || !power.hasPower()) {
			return Optional.empty();
		}
		PowerType actualType = power.getPowerType();
		RpsCheatRegistration match = null;
		for (Registration registration : snapshot) {
			if (powerKind != registration.powerKind()) {
				continue;
			}
			PowerType registeredType;
			try {
				registeredType = registration.powerType().get();
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().error(
						"RPS cheat power type supplier {} failed.",
						registration.owner(),
						error);
				continue;
			}
			if (registeredType != actualType) {
				continue;
			}
			if (match != null) {
				JojoMod.getLogger().error(
						"RPS cheat power type {} is registered by both {} and {}; "
								+ "the duplicate is rejected.",
						actualType,
						match.owner(),
						registration.owner());
				return Optional.empty();
			}
			match = new RpsCheatRegistration(
					registration.owner(), registration.spec());
		}
		return Optional.ofNullable(match);
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(REGISTRATIONS.keySet());
	}

	static synchronized void resetForTests() {
		REGISTRATIONS.clear();
		snapshot = List.of();
	}

	private enum PowerKind { STAND, PLAYER_POWER }

	private record Registration(
			ResourceLocation owner,
			PowerKind powerKind,
			Supplier<? extends PowerType> powerType,
			RpsCheatSpec spec) {}
}
