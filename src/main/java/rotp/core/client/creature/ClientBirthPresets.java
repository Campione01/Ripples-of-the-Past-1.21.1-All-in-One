package rotp.core.client.creature;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.api.creature.BirthOrder;

import net.minecraft.resources.ResourceLocation;

/** This client's copy of its player's birth orders per profile, as the server keeps them (TrBirthPresetPacket). */
public final class ClientBirthPresets {
	private static final Map<ResourceLocation, List<BirthOrder>> PRESETS = new ConcurrentHashMap<>();

	private ClientBirthPresets() {}

	public static List<BirthOrder> get(ResourceLocation profile) {
		return PRESETS.getOrDefault(profile, List.of());
	}

	public static void set(ResourceLocation profile, List<BirthOrder> orders) {
		if (orders.isEmpty()) {
			PRESETS.remove(profile);
		}
		else {
			PRESETS.put(profile, List.copyOf(orders));
		}
	}
}
