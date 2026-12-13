package rotp.core.api.overwrite;

import java.util.Map;
import java.util.Set;

import net.minecraft.resources.ResourceLocation;

/** Actual holdings remain distinct from effective data-pack upgrades, even when gates are off. */
public record TierView(Set<ResourceLocation> heldParts, Map<String, Double> values,
		Map<String, Boolean> gates, boolean unrestricted) {
	public TierView {
		heldParts = Set.copyOf(heldParts);
		values = Map.copyOf(values);
		gates = Map.copyOf(gates);
		if (values.values().stream().anyMatch(value -> !Double.isFinite(value))) {
			throw new IllegalArgumentException("Non-finite tier value");
		}
	}

	public double number(String key, double fallback) {
		return values.getOrDefault(key, fallback);
	}

	public boolean allows(String variant) {
		return unrestricted || gates.getOrDefault("", true) && gates.getOrDefault(variant, true);
	}
}
