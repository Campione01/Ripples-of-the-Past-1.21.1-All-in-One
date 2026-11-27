package rotp.core.api.stand;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.resources.ResourceLocation;

/** Identifies Stand abilities that post {@link ZeroingEvent}. Registration does not change ability admission. */
public final class ZeroingAbilities {
	private static final Set<Key> REGISTERED = ConcurrentHashMap.newKeySet();

	private ZeroingAbilities() {}

	/** Registers the Stand type ID and the exact name of the ability in its moveset. */
	public static void register(ResourceLocation standId, String abilityName) {
		REGISTERED.add(new Key(Objects.requireNonNull(standId, "standId"),
				Objects.requireNonNull(abilityName, "abilityName")));
	}

	/** Returns whether this Stand type and moveset ability name were registered together. */
	public static boolean isRegistered(ResourceLocation standId, String abilityName) {
		return REGISTERED.contains(new Key(standId, abilityName));
	}

	/** Removes a registration. Returns whether the pair was registered. */
	public static boolean unregister(ResourceLocation standId, String abilityName) {
		return REGISTERED.remove(new Key(standId, abilityName));
	}

	private record Key(ResourceLocation standId, String abilityName) {}
}
