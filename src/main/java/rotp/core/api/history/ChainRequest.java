package rotp.core.api.history;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a checkpoint chain is opened with.
 *
 * @param source        the ability it belongs to
 * @param depthTicks    how far back a rewind of the chain must reach at least, in ticks of the world's own time
 * @param stepTicks     normal sample interval. A rewind normally lands at least one depth and less than one depth
 *                      plus a step back. Under memory pressure, two-point mode can land up to (but not including)
 *                      twice the depth back: a landing whose successor the budget dropped is given up at twice the
 *                      depth, and the chain refuses until a newer sample is a depth old. While no checkpoint can be
 *                      taken at all (too many entities, failed samples), the last landing stays and grows older, also
 *                      when the budget dropped its successor before.
 * @param range         the reach of every checkpoint, as for a whole-world session
 * @param neededBy      the chain takes checkpoints only while a player this accepts is online, and holds nothing
 *                      otherwise; null: always
 * @param keptSavedData names of world saved data no checkpoint samples or rewinds, as
 *                      {@link WholeWorldRequest#keptSavedData()}
 */
public record ChainRequest(
		ResourceLocation source,
		int depthTicks,
		int stepTicks,
		WholeWorldRequest.Range range,
		@Nullable Predicate<ServerPlayer> neededBy,
		Set<String> keptSavedData) {

	/** More checkpoints than this would be more samples than a chain is worth. */
	public static final int MAX_CHECKPOINTS = 64;

	public ChainRequest {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(range, "range");
		keptSavedData = Set.copyOf(Objects.requireNonNull(keptSavedData, "keptSavedData"));
		if (stepTicks < 1 || depthTicks < stepTicks) {
			throw new IllegalArgumentException("a chain needs a step of at least one tick and a depth of at least a step");
		}
		if (depthTicks / stepTicks + 1 > MAX_CHECKPOINTS) {
			throw new IllegalArgumentException("a chain keeps at most " + MAX_CHECKPOINTS + " checkpoints");
		}
	}

	/** A chain of checkpoints that reach the chunks near players. */
	public static ChainRequest of(ResourceLocation source, int depthTicks, int stepTicks) {
		return new ChainRequest(source, depthTicks, stepTicks, WholeWorldRequest.Range.NEAR_PLAYERS, null, Set.of());
	}

	public ChainRequest neededBy(Predicate<ServerPlayer> needed) {
		return new ChainRequest(source, depthTicks, stepTicks, range, Objects.requireNonNull(needed, "needed"),
				keptSavedData);
	}

	public ChainRequest withRange(WholeWorldRequest.Range reach) {
		return new ChainRequest(source, depthTicks, stepTicks, reach, neededBy, keptSavedData);
	}

	public ChainRequest keepSavedData(String... names) {
		Set<String> kept = new LinkedHashSet<>(keptSavedData);
		for (String name : names) {
			kept.add(Objects.requireNonNull(name, "name"));
		}
		return new ChainRequest(source, depthTicks, stepTicks, range, neededBy, kept);
	}
}
