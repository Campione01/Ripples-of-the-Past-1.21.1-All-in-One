package rotp.core.api.client.time;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Resolves a factor in the range {@code (0, 1]}. A value of {@code 1}
 * preserves vanilla timing.
 *
 * <p>Particle and sound queries may come off the client thread, several at
 * once when a client mod ticks particles in parallel, so a provider only reads
 * state that is safe to read from any thread.</p>
 */
@FunctionalInterface
@OnlyIn(Dist.CLIENT)
public interface ClientRegionalTimeDilationProvider {
	float factor(ClientRegionalTimeDilationQuery query);
}
