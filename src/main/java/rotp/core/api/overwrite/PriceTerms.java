package rotp.core.api.overwrite;

import java.util.Map;
import java.util.Objects;

import net.minecraft.resources.ResourceLocation;

/**
 * The host selects the base price and computes the final total. Resource amounts are native
 * costs to display in a preview and settle only during a successful native commit.
 */
public record PriceTerms(String baseSelector, int units, double factor,
		Map<ResourceLocation, Double> resourceCosts, OperationSchema.Intent intent) {
	public PriceTerms {
		Objects.requireNonNull(baseSelector);
		Objects.requireNonNull(intent);
		resourceCosts = Map.copyOf(resourceCosts);
		if (units < 1 || !Double.isFinite(factor) || factor < 0
				|| resourceCosts.values().stream().anyMatch(cost -> !Double.isFinite(cost) || cost < 0)) {
			throw new IllegalArgumentException("Invalid price terms");
		}
	}
}
